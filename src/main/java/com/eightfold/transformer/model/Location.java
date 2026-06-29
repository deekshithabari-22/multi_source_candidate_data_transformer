package com.eightfold.transformer.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Canonical location. country is ISO-3166 alpha-2 (e.g. "US", "IN"). */
@JsonInclude(JsonInclude.Include.ALWAYS)
public class Location {
    public String city;
    public String region;
    public String country;

    public Location() {}
    public Location(String city, String region, String country) {
        this.city = city; this.region = region; this.country = country;
    }

    @JsonIgnore
    public boolean isEmpty() {
        return city == null && region == null && country == null;
    }
}

