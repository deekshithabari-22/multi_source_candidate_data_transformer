package com.eightfold.transformer.model;

/**
 * The set of input source types the pipeline understands, ordered loosely by
 * default trust. Each source carries a base reliability weight used during
 * conflict resolution and confidence scoring.
 *
 * <p>Group classification (per the assignment):
 * <ul>
 *   <li>STRUCTURED: {@link #RECRUITER_CSV}, {@link #ATS_JSON}</li>
 *   <li>UNSTRUCTURED: {@link #GITHUB}, {@link #RECRUITER_NOTES}</li>
 * </ul>
 */
public enum SourceType {
    ATS_JSON("ats_json", Group.STRUCTURED, 0.90),
    RECRUITER_CSV("recruiter_csv", Group.STRUCTURED, 0.85),
    GITHUB("github", Group.UNSTRUCTURED, 0.80),
    RECRUITER_NOTES("recruiter_notes", Group.UNSTRUCTURED, 0.50);

    public enum Group { STRUCTURED, UNSTRUCTURED }

    private final String id;
    private final Group group;
    private final double reliability;

    SourceType(String id, Group group, double reliability) {
        this.id = id;
        this.group = group;
        this.reliability = reliability;
    }

    public String id() { return id; }
    public Group group() { return group; }

    /** Base trust in [0,1] for values originating from this source. */
    public double reliability() { return reliability; }
}

