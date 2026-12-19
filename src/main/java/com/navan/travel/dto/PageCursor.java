package com.navan.travel.dto;

import com.navan.travel.exception.InvalidRequestException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

/** Keyset position: the (created_at, id) of the last row a client has seen. Opaque to clients. */
public record PageCursor(Instant createdAt, String id) {

    public String encode() {
        String raw = ChronoUnit.MICROS.between(Instant.EPOCH, createdAt) + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static PageCursor decode(String cursor) {
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8)
                    .split("\\|", 2);
            return new PageCursor(Instant.EPOCH.plus(Long.parseLong(parts[0]), ChronoUnit.MICROS), parts[1]);
        } catch (RuntimeException e) {
            throw new InvalidRequestException("cursor is not valid; use next_cursor from a previous page");
        }
    }
}
