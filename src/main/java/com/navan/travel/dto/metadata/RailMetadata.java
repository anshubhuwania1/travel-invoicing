package com.navan.travel.dto.metadata;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.List;

public record RailMetadata(@NotEmpty List<@NotNull @Valid Leg> legs) implements TransactionMetadata {

    public record Leg(
            @NotBlank String origin,
            @NotBlank String destination,
            @NotNull OffsetDateTime departure,
            @NotNull OffsetDateTime arrival,
            String trainNumber,
            @JsonProperty("class") String travelClass) {
    }
}
