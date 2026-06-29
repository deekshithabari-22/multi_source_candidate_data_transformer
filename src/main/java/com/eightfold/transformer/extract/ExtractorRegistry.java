package com.eightfold.transformer.extract;

import com.eightfold.transformer.model.SourceType;

import java.util.EnumMap;
import java.util.Map;

/** Maps a {@link SourceType} to the extractor that handles it. */
public final class ExtractorRegistry {
    private final Map<SourceType, SourceExtractor> byType = new EnumMap<>(SourceType.class);

    public ExtractorRegistry() {
        register(new RecruiterCsvExtractor());
        register(new AtsJsonExtractor());
        register(new GithubExtractor());
        register(new RecruiterNotesExtractor());
    }

    private void register(SourceExtractor e) { byType.put(e.type(), e); }

    public SourceExtractor get(SourceType type) {
        SourceExtractor e = byType.get(type);
        if (e == null) throw new IllegalArgumentException("No extractor for " + type);
        return e;
    }
}

