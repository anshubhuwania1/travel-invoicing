package com.navan.travel.dto;

import com.navan.travel.model.Invoice;
import java.math.BigDecimal;
import java.time.Instant;

/** Invoice header for lists; lines are only returned by GET /invoices/{id}. */
public record InvoiceSummary(
        String id, String currency, BigDecimal grandTotal, Instant createdAt, Instant updatedAt) {

    public static InvoiceSummary from(Invoice invoice) {
        return new InvoiceSummary(invoice.getId(), invoice.getCurrency(),
                Money.format(invoice.getTotal(), invoice.getCurrency()),
                invoice.getCreatedAt(), invoice.getUpdatedAt());
    }
}
