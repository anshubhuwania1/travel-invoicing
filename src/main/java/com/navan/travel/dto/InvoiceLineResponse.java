package com.navan.travel.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.navan.travel.model.InvoiceLine;
import com.navan.travel.model.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record InvoiceLineResponse(
        String transactionId,
        TransactionType type,
        String externalId,
        String currency,
        Instant occurredAt,
        BigDecimal total,
        List<TaxLineDto> taxLines,
        List<FeeLineDto> feeLines,
        JsonNode metadata) {

    public static InvoiceLineResponse from(InvoiceLine line) {
        String currency = line.getCurrency();
        return new InvoiceLineResponse(line.getTransactionId(), line.getType(), line.getExternalId(), currency,
                line.getOccurredAt(), Money.format(line.getTotal(), currency),
                line.getTaxLines().stream().map(tax -> TaxLineDto.from(tax, currency)).toList(),
                line.getFeeLines().stream().map(fee -> FeeLineDto.from(fee, currency)).toList(),
                line.getMetadata());
    }
}
