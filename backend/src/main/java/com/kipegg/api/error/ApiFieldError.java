package com.kipegg.api.error;

/** Field-level validation error matching the OpenAPI Error schema. */
public record ApiFieldError(String field, String message) {}
