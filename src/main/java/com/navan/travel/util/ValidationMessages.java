package com.navan.travel.util;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.constraints.AssertTrue;
import java.util.Collection;
import java.util.stream.Collectors;

/** Turns validation failures into one line that uses the JSON names clients send, not Java's. */
public final class ValidationMessages {

    private static final PropertyNamingStrategies.SnakeCaseStrategy JSON_NAMES =
            new PropertyNamingStrategies.SnakeCaseStrategy();

    private ValidationMessages() {
    }

    /** @param prefix put before each field, such as {@code "metadata."}; may be empty */
    public static String describe(Collection<? extends ConstraintViolation<?>> violations, String prefix) {
        return violations.stream().map(v -> describe(v, prefix)).sorted().collect(Collectors.joining("; "));
    }

    private static String describe(ConstraintViolation<?> violation, String prefix) {
        // An @AssertTrue method checks several fields, so its message names them and its path is no use.
        if (violation.getConstraintDescriptor().getAnnotation() instanceof AssertTrue) {
            return violation.getMessage();
        }
        String path = violation.getPropertyPath().toString().replace(".<list element>", "");
        return prefix + JSON_NAMES.translate(path) + ": " + violation.getMessage();
    }
}
