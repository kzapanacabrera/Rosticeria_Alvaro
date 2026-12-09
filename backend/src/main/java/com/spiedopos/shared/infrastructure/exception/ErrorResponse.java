package com.spiedopos.shared.infrastructure.exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(
        String title,
        int status,
        String detail,
        String instance,
        Instant timestamp,
        Map<String, String> invalidParams
) {
    public static ErrorResponse of(String title, int status, String detail, String instance) {
        return new ErrorResponse(title, status, detail, instance, Instant.now(), null);
    }

    public static ErrorResponse withValidation(String title, int status, String detail, String instance, Map<String, String> errors) {
        return new ErrorResponse(title, status, detail, instance, Instant.now(), errors);
    }
}
