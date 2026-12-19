package com.navan.travel.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** {@code totals} has one entry per kind of line (navan_fee split by fee_kind) plus grand_total. */
public record InvoiceResponse(
        String id,
        String currency,
        List<InvoiceLineResponse> lines,
        List<TaxLineDto> taxRollup,
        List<FeeLineDto> feeRollup,
        Map<String, BigDecimal> totals,
        Instant createdAt,
        Instant updatedAt) {
}
