package com.eightfold.transformer.project;

import com.eightfold.transformer.model.CanonicalProfile;
import com.eightfold.transformer.normalize.PhoneNormalizer;
import com.eightfold.transformer.normalize.SkillCanonicalizer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.*;

import java.util.Locale;

/**
 * The projection layer. Reads from the immutable canonical record and emits the
 * exact shape requested by an {@link OutputConfig}. The engine never changes -
 * only the config does. Output is validated (types + required) before return.
 */
public final class Projector {

    private final ObjectMapper mapper = new ObjectMapper();
    private final PhoneNormalizer phone = new PhoneNormalizer("US");
    private final SkillCanonicalizer skills = new SkillCanonicalizer();

    /** Default schema: the full canonical profile, as-is. */
    public ObjectNode projectDefault(CanonicalProfile profile) {
        return (ObjectNode) mapper.valueToTree(profile);
    }

    /** Custom schema: project + validate against {@code config}. */
    public ObjectNode project(CanonicalProfile profile, OutputConfig config) {
        JsonNode canonical = mapper.valueToTree(profile);
        ObjectNode out = mapper.createObjectNode();

        for (OutputConfig.FieldSpec f : config.fields) {
            if (f.path == null || f.path.isBlank())
                throw new ProjectionException("Field spec missing 'path'");

            JsonNode value = PathResolver.resolve(canonical, f.source());
            boolean missing = value == null || value.isMissingNode() || value.isNull()
                    || (value.isArray() && value.isEmpty());

            if (missing) {
                if (f.required)
                    throw new ProjectionException("Required field '" + f.path + "' is missing");
                switch (config.on_missing == null ? "null" : config.on_missing) {
                    case "omit" -> { continue; }
                    case "error" -> throw new ProjectionException(
                            "Field '" + f.path + "' is missing and on_missing=error");
                    default -> { setPath(out, f.path, NullNode.getInstance()); continue; }
                }
            }

            JsonNode normalized = normalize(value, f.normalize);
            JsonNode validated = validateType(f, normalized);
            setPath(out, f.path, validated);
        }

        if (config.include_confidence) {
            out.put("overall_confidence", profile.overall_confidence);
        }
        if (config.include_provenance) {
            out.set("provenance", mapper.valueToTree(profile.provenance));
        }
        return out;
    }

    // ---------------- normalization ----------------

    private JsonNode normalize(JsonNode node, String norm) {
        if (norm == null || norm.isBlank()) return node;
        if (node.isArray()) {
            ArrayNode arr = mapper.createArrayNode();
            for (JsonNode el : node) arr.add(normalizeScalar(el, norm));
            return arr;
        }
        return normalizeScalar(node, norm);
    }

    private JsonNode normalizeScalar(JsonNode node, String norm) {
        if (!node.isTextual()) return node;
        String v = node.asText();
        return switch (norm.toLowerCase(Locale.ENGLISH)) {
            case "e164" -> textOrNull(phone.toE164(v));
            case "canonical" -> {
                SkillCanonicalizer.Result r = skills.canonicalize(v);
                yield textOrNull(r == null ? null : r.canonical());
            }
            case "lower" -> new TextNode(v.toLowerCase(Locale.ENGLISH));
            case "upper" -> new TextNode(v.toUpperCase(Locale.ENGLISH));
            default -> node;
        };
    }

    private JsonNode textOrNull(String s) {
        return s == null ? NullNode.getInstance() : new TextNode(s);
    }

    // ---------------- type validation ----------------

    private JsonNode validateType(OutputConfig.FieldSpec f, JsonNode node) {
        String type = f.type == null ? "string" : f.type.toLowerCase(Locale.ENGLISH).replace(" ", "");
        switch (type) {
            case "string":
                if (node.isArray()) { // tolerate single-element arrays from [] paths
                    if (node.size() == 1) return node.get(0);
                    throw new ProjectionException("Field '" + f.path + "' expected string but got array");
                }
                if (!(node.isTextual() || node.isNull()))
                    throw new ProjectionException("Field '" + f.path + "' expected string");
                return node;
            case "string[]":
            case "stringl]": // tolerate the assignment's OCR'd type name
            case "stringl":
            case "array":
                if (node.isArray()) return node;
                ArrayNode wrap = mapper.createArrayNode();
                if (!node.isNull()) wrap.add(node);
                return wrap;
            case "number":
                if (node.isNumber() || node.isNull()) return node;
                throw new ProjectionException("Field '" + f.path + "' expected number");
            case "boolean":
                if (node.isBoolean() || node.isNull()) return node;
                throw new ProjectionException("Field '" + f.path + "' expected boolean");
            case "object":
                if (node.isObject() || node.isNull()) return node;
                throw new ProjectionException("Field '" + f.path + "' expected object");
            default:
                return node; // unknown declared type: pass through
        }
    }

    // ---------------- nested set ----------------

    private void setPath(ObjectNode root, String dottedPath, JsonNode value) {
        String[] parts = dottedPath.split("\\.");
        ObjectNode cur = root;
        for (int i = 0; i < parts.length - 1; i++) {
            JsonNode child = cur.get(parts[i]);
            ObjectNode on;
            if (child instanceof ObjectNode existing) {
                on = existing;
            } else {
                on = mapper.createObjectNode();
                cur.set(parts[i], on);
            }
            cur = on;
        }
        cur.set(parts[parts.length - 1], value);
    }
}

