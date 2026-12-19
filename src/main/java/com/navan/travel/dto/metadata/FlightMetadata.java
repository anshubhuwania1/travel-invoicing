package com.navan.travel.dto.metadata;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record FlightMetadata(
        @NotBlank String origin,
        @NotBlank String destination,
        @NotNull @PositiveOrZero BigDecimal fare,
        @NotEmpty List<@NotNull @Valid Coupon> coupons) implements TransactionMetadata {

    @Override
    public List<BigDecimal> amounts() {
        return List.of(fare);
    }

    public record Coupon(
            @NotBlank String flightNumber,
            String carrier,
            @NotBlank String from,
            @NotBlank String to,
            @NotNull OffsetDateTime departure,
            @NotNull OffsetDateTime arrival) {
    }
}
