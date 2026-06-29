package com.eightfold.transformer.normalize;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NormalizerTest {

    @Test
    void phoneToE164() {
        PhoneNormalizer us = new PhoneNormalizer("US");
        assertEquals("+14155552671", us.toE164("(415) 555-2671"));
        assertEquals("+14155552671", us.toE164("415-555-2671"));
        assertEquals("+442079460958", us.toE164("+44 20 7946 0958"));
        // Garbage -> null, never invented.
        assertNull(us.toE164("not a phone"));
        assertNull(us.toE164(""));
        assertNull(us.toE164(null));
    }

    @Test
    void datesToYearMonth() {
        DateNormalizer d = new DateNormalizer();
        assertEquals("2021-03", d.toYearMonth("2021-03"));
        assertEquals("2021-03", d.toYearMonth("03/2021"));
        assertEquals("2021-03", d.toYearMonth("March 2021"));
        assertEquals("2021-03", d.toYearMonth("Mar 2021"));
        assertEquals("2018-01", d.toYearMonth("2018"));
        assertNull(d.toYearMonth("present"));
        assertNull(d.toYearMonth("2021-13")); // invalid month
        assertNull(d.toYearMonth("garbage"));
    }

    @Test
    void countryToIso2() {
        CountryNormalizer c = new CountryNormalizer();
        assertEquals("US", c.toIso2("United States"));
        assertEquals("US", c.toIso2("USA"));
        assertEquals("GB", c.toIso2("UK"));
        assertEquals("IN", c.toIso2("India"));
        assertEquals("IN", c.toIso2("in"));
        assertNull(c.toIso2("Atlantis"));
    }

    @Test
    void skillCanonicalization() {
        SkillCanonicalizer s = new SkillCanonicalizer();
        assertEquals("JavaScript", s.canonicalize("js").canonical());
        assertEquals("JavaScript", s.canonicalize("JavaScript.").canonical()); // trailing period
        assertEquals("React", s.canonicalize("reactjs").canonical());
        assertEquals("Amazon Web Services", s.canonicalize("aws").canonical());
        // Unknown skill is kept (honest), flagged not-known.
        SkillCanonicalizer.Result unknown = s.canonicalize("Blockchain");
        assertEquals("Blockchain", unknown.canonical());
        assertFalse(unknown.known());
    }
}

