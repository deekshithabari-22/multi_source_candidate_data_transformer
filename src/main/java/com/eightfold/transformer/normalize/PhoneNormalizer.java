package com.eightfold.transformer.normalize;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber;

/**
 * Normalizes free-form phone numbers to E.164 (e.g. "+14155552671").
 * Falls back to null when the input cannot be parsed into a valid number -
 * we never invent a value.
 */
public final class PhoneNormalizer {
    private static final PhoneNumberUtil UTIL = PhoneNumberUtil.getInstance();

    /** Default region used when the number has no country code. */
    private final String defaultRegion;

    public PhoneNormalizer(String defaultRegion) {
        this.defaultRegion = defaultRegion == null ? "US" : defaultRegion;
    }

    /** @return E.164 string, or null if the input is blank/unparseable/invalid. */
    public String toE164(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        try {
            Phonenumber.PhoneNumber n = UTIL.parse(trimmed, defaultRegion);
            if (!UTIL.isValidNumber(n)) return null;
            return UTIL.format(n, PhoneNumberUtil.PhoneNumberFormat.E164);
        } catch (NumberParseException e) {
            return null;
        }
    }
}

