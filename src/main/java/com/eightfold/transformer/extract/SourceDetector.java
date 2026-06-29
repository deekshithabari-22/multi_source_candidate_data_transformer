package com.eightfold.transformer.extract;

import com.eightfold.transformer.model.SourceType;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Step 1 of the pipeline: "detect". Infers the {@link SourceType} of a file from
 * its name and a sniff of its content, so callers can just point at files
 * without declaring types. An explicit type always wins over detection.
 */
public final class SourceDetector {

    private SourceDetector() {}

    public static SourceType detect(String fileName, byte[] content) {
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ENGLISH);
        String head = sniff(content);

        // Filename hints first (cheap + explicit).
        if (name.contains("github")) return SourceType.GITHUB;
        if (name.contains("notes"))  return SourceType.RECRUITER_NOTES;
        if (name.endsWith(".csv"))   return SourceType.RECRUITER_CSV;

        if (name.endsWith(".json")) {
            return looksLikeGithub(head) ? SourceType.GITHUB : SourceType.ATS_JSON;
        }
        if (name.endsWith(".txt"))   return SourceType.RECRUITER_NOTES;

        // Content sniff fallback when extension is missing/unknown.
        String trimmed = head.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return looksLikeGithub(head) ? SourceType.GITHUB : SourceType.ATS_JSON;
        }
        if (trimmed.contains(",") && trimmed.contains("\n")) return SourceType.RECRUITER_CSV;
        return SourceType.RECRUITER_NOTES;
    }

    private static boolean looksLikeGithub(String head) {
        String h = head.toLowerCase(Locale.ENGLISH);
        return h.contains("html_url") || h.contains("\"login\"") || h.contains("public_repos");
    }

    private static String sniff(byte[] content) {
        if (content == null) return "";
        int n = Math.min(content.length, 2048);
        return new String(content, 0, n, StandardCharsets.UTF_8);
    }
}

