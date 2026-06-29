package com.eightfold.transformer.extract;

import com.eightfold.transformer.model.ExtractedRecord;
import com.eightfold.transformer.model.SourceType;

import java.util.List;

/**
 * Turns the raw bytes of one input source into zero or more
 * {@link ExtractedRecord}s (a CSV yields many, a single GitHub profile yields
 * one). Implementations MUST be robust: a malformed/empty source returns an
 * empty list rather than throwing, so one bad file never crashes the run.
 */
public interface SourceExtractor {
    SourceType type();

    /** @return extracted records; never null, empty on garbage input. */
    List<ExtractedRecord> extract(byte[] content);
}

