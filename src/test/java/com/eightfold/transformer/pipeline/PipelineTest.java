package com.eightfold.transformer.pipeline;

import com.eightfold.transformer.model.CanonicalProfile;
import com.eightfold.transformer.project.OutputConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PipelineTest {

    private static Pipeline.Input in(String name, String content) {
        return new Pipeline.Input(name, content.getBytes(StandardCharsets.UTF_8));
    }

    private CanonicalProfile jane(Pipeline.Result r) {
        return r.profiles().stream()
                .filter(p -> "Jane Doe".equals(p.full_name))
                .findFirst().orElseThrow();
    }

    /** End-to-end merge across a structured + an unstructured source. */
    @Test
    void mergesAcrossSourcesWithProvenanceAndConfidence() {
        Pipeline p = new Pipeline("US");
        Pipeline.Result r = p.run(List.of(
                in("recruiter.csv",
                        "name,email,phone,current_company,title\n" +
                        "Jane Doe,jane@x.com,(415) 555-2671,Acme,Engineer"),
                in("github.json",
                        "{\"name\":\"Jane Doe\",\"html_url\":\"https://github.com/jane\"," +
                        "\"location\":\"San Francisco, USA\",\"repos\":[{\"language\":\"Go\"}]}")
        ));

        CanonicalProfile jane = jane(r);
        assertEquals(List.of("jane@x.com"), jane.emails);
        assertEquals(List.of("+14155552671"), jane.phones);          // E.164
        assertEquals("US", jane.location.country);                    // ISO-3166
        assertEquals("https://github.com/jane", jane.links.github);   // linked by name
        assertTrue(jane.skills.stream().anyMatch(s -> s.name.equals("Go")));
        assertFalse(jane.provenance.isEmpty());                       // explainable
        assertTrue(jane.overall_confidence > 0 && jane.overall_confidence <= 1);
    }

    /** Conflicting full_name: the higher-reliability source (ATS) must win. */
    @Test
    void conflictResolutionPrefersReliableSource() {
        Pipeline p = new Pipeline("US");
        Pipeline.Result r = p.run(List.of(
                in("notes.txt", "Janie Doe\nemail jane@x.com\n5 years"),
                in("ats.json", "{\"display_name\":\"Jane Doe\",\"email\":\"jane@x.com\"}")
        ));
        assertEquals("Jane Doe", jane(r).full_name);
    }

    /** A garbage source must not crash the run; it becomes a warning. */
    @Test
    void garbageSourceDegradesGracefully() {
        Pipeline p = new Pipeline("US");
        Pipeline.Result r = p.run(List.of(
                in("broken.json", "{ not valid json :: "),
                in("ats.json", "{\"display_name\":\"Solo\",\"email\":\"solo@x.com\"}")
        ));
        assertEquals(1, r.profiles().size());
        assertEquals("Solo", r.profiles().get(0).full_name);
        assertFalse(r.warnings().isEmpty());
    }

    /** Same inputs in any order produce identical output (determinism). */
    @Test
    void deterministicAcrossInputOrder() throws Exception {
        var a = in("ats.json", "{\"display_name\":\"Jane Doe\",\"email\":\"jane@x.com\"}");
        var b = in("notes.txt", "Jane Doe\njane@x.com\nStrong in: js, aws");
        ObjectMapper m = new ObjectMapper();
        String r1 = m.writeValueAsString(new Pipeline("US").run(List.of(a, b)).profiles());
        String r2 = m.writeValueAsString(new Pipeline("US").run(List.of(b, a)).profiles());
        assertEquals(r1, r2);
    }

    /** Custom config: projection + remap + required-missing => error. */
    @Test
    void customConfigProjectsAndValidates() {
        Pipeline p = new Pipeline("US");
        Pipeline.Result r = p.run(List.of(
                in("ats.json", "{\"display_name\":\"Jane Doe\",\"email\":\"jane@x.com\"," +
                        "\"competencies\":[\"js\",\"aws\"]}")
        ));

        OutputConfig cfg = new OutputConfig();
        OutputConfig.FieldSpec name = new OutputConfig.FieldSpec();
        name.path = "full_name"; name.required = true;
        OutputConfig.FieldSpec email = new OutputConfig.FieldSpec();
        email.path = "primary_email"; email.from = "emails[0]"; email.required = true;
        OutputConfig.FieldSpec skills = new OutputConfig.FieldSpec();
        skills.path = "skills"; skills.from = "skills[].name"; skills.type = "string[]";
        cfg.fields = List.of(name, email, skills);
        cfg.include_confidence = true;

        List<ObjectNode> out = p.project(r.profiles(), cfg);
        ObjectNode o = out.get(0);
        assertEquals("Jane Doe", o.get("full_name").asText());
        assertEquals("jane@x.com", o.get("primary_email").asText());
        assertTrue(o.get("skills").isArray());
        assertTrue(o.has("overall_confidence"));
    }
}

