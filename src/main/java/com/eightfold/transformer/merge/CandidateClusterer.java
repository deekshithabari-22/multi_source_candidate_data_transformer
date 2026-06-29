package com.eightfold.transformer.merge;

import com.eightfold.transformer.model.ExtractedRecord;
import com.eightfold.transformer.normalize.TextNormalizer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Step "cluster/dedup": groups per-source records that refer to the SAME person.
 *
 * <p>Match keys, in priority order: normalized email, then E.164 phone, then a
 * normalized full-name key. Records are linked transitively via a union-find, so
 * A(email)~B and B(phone)~C end up in one cluster. Clusters are returned in a
 * deterministic order (by their smallest identifying key).
 */
public final class CandidateClusterer {

    public List<List<ExtractedRecord>> cluster(List<ExtractedRecord> records) {
        int n = records.size();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;

        Map<String, Integer> emailOwner = new HashMap<>();
        Map<String, Integer> phoneOwner = new HashMap<>();

        // Pass 1: union by STRONG keys only (email, phone).
        for (int i = 0; i < n; i++) {
            ExtractedRecord r = records.get(i);
            for (String e : r.emails) link(parent, emailOwner, "e:" + e, i);
            for (String p : r.phones) link(parent, phoneOwner, "p:" + p, i);
        }

        // Pass 2: attach name-only records (no email/phone) to a strong cluster,
        // but ONLY when the name maps to exactly one such cluster - otherwise an
        // ambiguous name (two different "John Smith"s) is left as its own profile.
        Map<String, java.util.Set<Integer>> nameToRoots = new HashMap<>();
        for (int i = 0; i < n; i++) {
            ExtractedRecord r = records.get(i);
            boolean strong = !r.emails.isEmpty() || !r.phones.isEmpty();
            String nk = TextNormalizer.nameKey(r.fullName);
            if (strong && nk != null) {
                nameToRoots.computeIfAbsent(nk, k -> new java.util.HashSet<>()).add(find(parent, i));
            }
        }
        for (int i = 0; i < n; i++) {
            ExtractedRecord r = records.get(i);
            boolean weakOnly = r.emails.isEmpty() && r.phones.isEmpty();
            String nk = TextNormalizer.nameKey(r.fullName);
            if (weakOnly && nk != null) {
                java.util.Set<Integer> roots = nameToRoots.get(nk);
                if (roots != null && roots.size() == 1) {
                    union(parent, roots.iterator().next(), i);
                }
            }
        }

        Map<Integer, List<ExtractedRecord>> groups = new HashMap<>();
        for (int i = 0; i < n; i++) {
            groups.computeIfAbsent(find(parent, i), k -> new ArrayList<>()).add(records.get(i));
        }

        // Deterministic ordering: sort clusters by their minimal sort-key.
        List<List<ExtractedRecord>> result = new ArrayList<>(groups.values());
        result.sort((a, b) -> clusterKey(a).compareTo(clusterKey(b)));
        return result;
    }

    private static String clusterKey(List<ExtractedRecord> g) {
        String best = "~"; // high sentinel
        for (ExtractedRecord r : g) {
            for (String e : r.emails) if (e.compareTo(best) < 0) best = e;
            if (r.fullName != null) {
                String nk = TextNormalizer.nameKey(r.fullName);
                if (nk != null && nk.compareTo(best) < 0) best = nk;
            }
        }
        return best;
    }

    private static void link(int[] parent, Map<String, Integer> owner, String key, int idx) {
        Integer prev = owner.putIfAbsent(key, idx);
        if (prev != null) union(parent, prev, idx);
    }

    private static int find(int[] parent, int x) {
        while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x]; }
        return x;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a), rb = find(parent, b);
        if (ra != rb) parent[Math.max(ra, rb)] = Math.min(ra, rb);
    }
}

