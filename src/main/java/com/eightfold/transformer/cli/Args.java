package com.eightfold.transformer.cli;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Minimal, dependency-free CLI argument parser (flags, options, and lists). */
final class Args {
    private final Map<String, List<String>> values = new HashMap<>();

    static Args parse(String[] argv) {
        Args a = new Args();
        String current = null;
        for (String token : argv) {
            if (token.startsWith("--")) {
                current = token;
                a.values.computeIfAbsent(current, k -> new ArrayList<>());
            } else if (current != null) {
                a.values.get(current).add(token);
            }
        }
        return a;
    }

    boolean flag(String key) { return values.containsKey(key); }

    String opt(String key, String dflt) {
        List<String> v = values.get(key);
        return (v == null || v.isEmpty()) ? dflt : v.get(0);
    }

    int intOpt(String key, int dflt) {
        String v = opt(key, null);
        if (v == null) return dflt;
        try { return Integer.parseInt(v); } catch (NumberFormatException e) { return dflt; }
    }

    List<String> listOpt(String key) {
        return values.getOrDefault(key, new ArrayList<>());
    }
}

