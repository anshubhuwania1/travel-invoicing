package com.navan.travel.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.navan.travel.model.TransactionType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Null means "leave unchanged". type, external_id and currency are immutable; they are read only
 * so that an attempt to change them is rejected rather than silently ignored.
 */
public record UpdateTransactionRequest(
        TransactionType type,
        String externalId,
        String currency,
        Instant occurredAt,
        @PositiveOrZero @Digits(integer = 12, fraction = 4) BigDecimal total,
        @Size(max = 100) List<@NotNull @Valid TaxLineDto> taxLines,
        @Size(max = 100) List<@NotNull @Valid FeeLineDto> feeLines,
        JsonNode metadata) {

    public boolean changesNothing() {
        return occurredAt == null && total == null && taxLines == null && feeLines == null && metadata == null;
    }
}
