package com.eightfold.transformer.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A provenance record: which canonical field a value landed in, which source it
 * came from, and the method used to derive/normalize it. This is what makes the
 * pipeline explainable.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Provenance {
    public String field;   // canonical path, e.g. "emails[0]", "skills[2].name"
    public String source;  // SourceType id, e.g. "ats_json"
    public String method;  // how it was derived, e.g. "highest_reliability", "union", "regex_extract"

    public Provenance() {}
    public Provenance(String field, String source, String method) {
        this.field = field; this.source = source; this.method = method;
    }
}

