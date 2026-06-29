package com.eightfold.transformer.merge;

import java.util.Collection;

/** Confidence math shared across the merge stage. All outputs are in [0,1]. */
public final class Confidence {
    private Confidence() {}

    /**
     * Noisy-OR combination: independent sources that agree reinforce each other.
     * c = 1 - prod(1 - w_i). Capped at 0.99 so we never claim certainty.
     */
    public static double noisyOr(Collection<Double> weights) {
        double product = 1.0;
        for (double w : weights) product *= (1.0 - clamp01(w));
        return round(Math.min(0.99, 1.0 - product));
    }

    /** Multiplicative penalty applied when conflicting values exist for a field. */
    public static double penalizeForConflict(double base, int distinctValues) {
        if (distinctValues <= 1) return round(base);
        // Each additional competing value shaves a bit of confidence.
        double penalty = Math.pow(0.85, distinctValues - 1);
        return round(base * penalty);
    }

    public static double clamp01(double v) { return Math.max(0.0, Math.min(1.0, v)); }

    public static double round(double v) { return Math.round(v * 1000.0) / 1000.0; }
}

