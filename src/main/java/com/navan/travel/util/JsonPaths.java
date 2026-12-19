package com.navan.travel.util;

import com.fasterxml.jackson.databind.JsonMappingException;

public final class JsonPaths {

    private JsonPaths() {
    }

    /** Path of the field that failed to bind, such as {@code coupons[0].departure}; may be empty. */
    public static String of(JsonMappingException e) {
        StringBuilder path = new StringBuilder();
        for (JsonMappingException.Reference ref : e.getPath()) {
            if (ref.getFieldName() == null) {
                path.append('[').append(ref.getIndex()).append(']');
            } else {
                path.append(path.isEmpty() ? "" : ".").append(ref.getFieldName());
            }
        }
        return path.toString();
    }
}
