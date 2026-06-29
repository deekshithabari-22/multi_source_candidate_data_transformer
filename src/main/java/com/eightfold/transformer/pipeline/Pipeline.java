package com.eightfold.transformer.pipeline;

import com.eightfold.transformer.extract.ExtractorRegistry;
import com.eightfold.transformer.extract.SourceDetector;
import com.eightfold.transformer.extract.SourceExtractor;
import com.eightfold.transformer.merge.CandidateClusterer;
import com.eightfold.transformer.merge.ProfileMerger;
import com.eightfold.transformer.model.CanonicalProfile;
import com.eightfold.transformer.model.ExtractedRecord;
import com.eightfold.transformer.model.SourceType;
import com.eightfold.transformer.normalize.RecordNormalizer;
import com.eightfold.transformer.project.DefaultSchemaValidator;
import com.eightfold.transformer.project.OutputConfig;
import com.eightfold.transformer.project.Projector;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/**
 * End-to-end engine. One instance is reusable and stateless across runs.
 *
 * <pre>
 *   detect -> extract -> normalize -> cluster(dedup) -> merge(+confidence)
 *          -> validate(canonical) -> project(default | custom config)
 * </pre>
 *
 * Robustness contract: a missing or garbage source is logged as a warning and
 * skipped; it never aborts the run. Determinism contract: same inputs (in any
 * order) produce the same output.
 */
public final class Pipeline {

    /** One raw input: a logical name (used for detection) plus its bytes. */
    public record Input(String name, byte[] content) {}

    /** A warning collected during a run (e.g. a source that failed to parse). */
    public record Warning(String source, String message) {}

    /** Result of a run: the canonical profiles plus any non-fatal warnings. */
    public record Result(List<CanonicalProfile> profiles, List<Warning> warnings) {}

    private final ExtractorRegistry extractors = new ExtractorRegistry();
    private final CandidateClusterer clusterer = new CandidateClusterer();
    private final ProfileMerger merger = new ProfileMerger();
    private final DefaultSchemaValidator validator = new DefaultSchemaValidator();
    private final Projector projector = new Projector();
    private final RecordNormalizer normalizer;

    public Pipeline(String defaultPhoneRegion) {
        this.normalizer = new RecordNormalizer(defaultPhoneRegion);
    }

    /** Runs detect -> extract -> normalize -> cluster -> merge -> validate. */
    public Result run(List<Input> inputs) {
        List<ExtractedRecord> records = new ArrayList<>();
        List<Warning> warnings = new ArrayList<>();

        for (Input in : inputs) {
            try {
                SourceType type = SourceDetector.detect(in.name(), in.content());
                SourceExtractor extractor = extractors.get(type);
                List<ExtractedRecord> extracted = extractor.extract(in.content());
                if (extracted.isEmpty()) {
                    warnings.add(new Warning(in.name(),
                            "no usable records extracted (empty/garbage/unrecognized)"));
                }
                for (ExtractedRecord r : extracted) {
                    ExtractedRecord normalized = normalizer.normalize(r);
                    // Drop records that lost all signal during normalization
                    // (e.g. a CSV row whose only value was an invalid email).
                    if (normalized != null && normalized.hasSignal()) records.add(normalized);
                }
            } catch (RuntimeException e) {
                // Degrade gracefully: one bad source cannot crash the run.
                warnings.add(new Warning(in.name(), "failed to process: " + e.getMessage()));
            }
        }

        List<CanonicalProfile> profiles = new ArrayList<>();
        for (List<ExtractedRecord> cluster : clusterer.cluster(records)) {
            CanonicalProfile profile = merger.merge(cluster);
            try {
                validator.validate(profile); // never return an invalid profile silently
            } catch (DefaultSchemaValidator.ValidationException ve) {
                warnings.add(new Warning(profile.candidate_id, "validation: " + ve.issues));
            }
            profiles.add(profile);
        }
        return new Result(profiles, warnings);
    }

    /** Default-schema JSON for every profile. */
    public List<ObjectNode> projectDefault(List<CanonicalProfile> profiles) {
        List<ObjectNode> out = new ArrayList<>();
        for (CanonicalProfile p : profiles) out.add(projector.projectDefault(p));
        return out;
    }

    /** Custom-schema JSON for every profile, validated against {@code config}. */
    public List<ObjectNode> project(List<CanonicalProfile> profiles, OutputConfig config) {
        List<ObjectNode> out = new ArrayList<>();
        for (CanonicalProfile p : profiles) out.add(projector.project(p, config));
        return out;
    }
}


