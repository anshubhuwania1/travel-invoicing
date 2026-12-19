package com.navan.travel.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.navan.travel.model.TransactionType;
import com.navan.travel.model.TravelTransaction;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record TransactionResponse(
        String id,
        TransactionType type,
        String externalId,
        String currency,
        Instant occurredAt,
        BigDecimal total,
        List<TaxLineDto> taxLines,
        List<FeeLineDto> feeLines,
        JsonNode metadata,
        Instant createdAt,
        Instant updatedAt) {

    public static TransactionResponse from(TravelTransaction t) {
        String currency = t.getCurrency();
        return new TransactionResponse(t.getId(), t.getType(), t.getExternalId(), currency, t.getOccurredAt(),
                Money.format(t.getTotal(), currency),
                t.getTaxLines().stream().map(line -> TaxLineDto.from(line, currency)).toList(),
                t.getFeeLines().stream().map(line -> FeeLineDto.from(line, currency)).toList(),
                t.getMetadata(), t.getCreatedAt(), t.getUpdatedAt());
    }
}
