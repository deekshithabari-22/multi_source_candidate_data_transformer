package com.eightfold.transformer.project;

import com.eightfold.transformer.model.CanonicalProfile;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProjectorTest {

    private CanonicalProfile sample() {
        CanonicalProfile p = new CanonicalProfile();
        p.candidate_id = "cand_1";
        p.full_name = "Jane Doe";
        p.emails = List.of("jane@x.com");
        p.overall_confidence = 0.9;
        return p; // note: no phones -> phones[0] is missing
    }

    private OutputConfig.FieldSpec spec(String path, String from, boolean required) {
        OutputConfig.FieldSpec f = new OutputConfig.FieldSpec();
        f.path = path; f.from = from; f.required = required;
        return f;
    }

    @Test
    void requiredMissingThrows() {
        OutputConfig cfg = new OutputConfig();
        cfg.fields = List.of(spec("phone", "phones[0]", true));
        assertThrows(ProjectionException.class, () -> new Projector().project(sample(), cfg));
    }

    @Test
    void onMissingNullEmitsNull() {
        OutputConfig cfg = new OutputConfig();
        cfg.on_missing = "null";
        cfg.fields = List.of(spec("phone", "phones[0]", false));
        ObjectNode out = new Projector().project(sample(), cfg);
        assertTrue(out.has("phone"));
        assertTrue(out.get("phone").isNull());
    }

    @Test
    void onMissingOmitSkipsField() {
        OutputConfig cfg = new OutputConfig();
        cfg.on_missing = "omit";
        cfg.fields = List.of(spec("phone", "phones[0]", false),
                             spec("name", "full_name", true));
        ObjectNode out = new Projector().project(sample(), cfg);
        assertFalse(out.has("phone"));
        assertEquals("Jane Doe", out.get("name").asText());
    }

    @Test
    void nestedOutputPathCreatesObject() {
        OutputConfig cfg = new OutputConfig();
        cfg.fields = List.of(spec("contact.email", "emails[0]", false));
        ObjectNode out = new Projector().project(sample(), cfg);
        assertEquals("jane@x.com", out.get("contact").get("email").asText());
    }
}

