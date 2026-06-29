package com.eightfold.transformer.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.MissingNode;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves a canonical path against a JSON tree. Supported syntax:
 * <ul>
 *   <li>dotted objects: {@code location.city}</li>
 *   <li>array index: {@code emails[0]}</li>
 *   <li>array wildcard + projection: {@code skills[].name} -> array of all names</li>
 * </ul>
 * Returns {@link MissingNode} when any segment is absent, so callers can apply
 * the configured missing-value policy.
 */
public final class PathResolver {

    private static final Pattern SEGMENT = Pattern.compile("([^.\\[\\]]+)(\\[(\\d*)])?");

    private PathResolver() {}

    public static JsonNode resolve(JsonNode root, String path) {
        if (path == null || path.isBlank()) return MissingNode.getInstance();
        List<JsonNode> current = new ArrayList<>();
        current.add(root);
        boolean fanned = false; // have we hit a [] wildcard that produced a list?

        for (String rawSeg : path.split("\\.")) {
            Matcher m = SEGMENT.matcher(rawSeg);
            if (!m.matches()) return MissingNode.getInstance();
            String key = m.group(1);
            boolean hasBracket = m.group(2) != null;
            String idxStr = m.group(3);

            List<JsonNode> next = new ArrayList<>();
            for (JsonNode node : current) {
                JsonNode child = node == null ? null : node.get(key);
                if (child == null || child.isMissingNode()) continue;
                if (!hasBracket) {
                    next.add(child);
                } else if (idxStr != null && !idxStr.isEmpty()) {
                    JsonNode el = child.get(Integer.parseInt(idxStr));
                    if (el != null) next.add(el);
                } else {
                    // wildcard [] over an array
                    fanned = true;
                    if (child.isArray()) child.forEach(next::add);
                }
            }
            current = next;
            if (current.isEmpty()) return MissingNode.getInstance();
        }

        if (fanned) {
            ArrayNode arr = JsonNodeFactory.instance.arrayNode();
            current.forEach(arr::add);
            return arr;
        }
        return current.isEmpty() ? MissingNode.getInstance() : current.get(0);
    }
}

