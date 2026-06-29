package com.eightfold.transformer.project;

/** Thrown when projection or schema validation fails (e.g. a required field is missing). */
public class ProjectionException extends RuntimeException {
    public ProjectionException(String message) { super(message); }
}

