package com.navan.travel.service;

import com.navan.travel.dto.FeeLineDto;
import com.navan.travel.dto.InvoiceLineResponse;
import com.navan.travel.dto.InvoiceResponse;
import com.navan.travel.dto.Money;
import com.navan.travel.dto.TaxLineDto;
import com.navan.travel.model.FeeLine;
import com.navan.travel.model.Invoice;
import com.navan.travel.model.InvoiceLine;
import com.navan.travel.model.TaxLine;
import com.navan.travel.model.TransactionType;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Builds the invoice document, including rollups and per-type totals. It reads only the invoice's
 * own frozen lines, so deriving these on each read always gives the same answer.
 */
final class InvoiceAssembler {

    private record TaxKey(String name, BigDecimal rate) {
    }

    private InvoiceAssembler() {
    }

    static InvoiceResponse toResponse(Invoice invoice) {
        List<InvoiceLine> lines = invoice.getLines();
        String currency = invoice.getCurrency();
        return new InvoiceResponse(invoice.getId(), currency,
                lines.stream().map(InvoiceLineResponse::from).toList(),
                taxRollup(lines, currency), feeRollup(lines, currency), totals(invoice, lines),
                invoice.getCreatedAt(), invoice.getUpdatedAt());
    }

    /** One row per (name, rate). VAT at 7%, VAT at 19% and VAT with no rate stay separate. */
    private static List<TaxLineDto> taxRollup(List<InvoiceLine> lines, String currency) {
        Map<TaxKey, BigDecimal> sums = new LinkedHashMap<>();
        for (InvoiceLine line : lines) {
            for (TaxLine tax : line.getTaxLines()) {
                sums.merge(new TaxKey(tax.name(), tax.rate()), tax.amount(), BigDecimal::add);
            }
        }
        return sums.entrySet().stream()
                .map(e -> new TaxLineDto(e.getKey().name(), e.getKey().rate(),
                        Money.format(e.getValue(), currency)))
                .toList();
    }

    private static List<FeeLineDto> feeRollup(List<InvoiceLine> lines, String currency) {
        Map<String, BigDecimal> sums = new LinkedHashMap<>();
        for (InvoiceLine line : lines) {
            for (FeeLine fee : line.getFeeLines()) {
                sums.merge(fee.name(), fee.amount(), BigDecimal::add);
            }
        }
        return sums.entrySet().stream()
                .map(e -> new FeeLineDto(e.getKey(), Money.format(e.getValue(), currency)))
                .toList();
    }

    private static Map<String, BigDecimal> totals(Invoice invoice, List<InvoiceLine> lines) {
        Map<String, BigDecimal> totals = new LinkedHashMap<>();
        for (InvoiceLine line : lines) {
            totals.merge(category(line), line.getTotal(), BigDecimal::add);
        }
        totals.put("grand_total", invoice.getTotal());
        totals.replaceAll((category, amount) -> Money.format(amount, invoice.getCurrency()));
        return totals;
    }

    private static String category(InvoiceLine line) {
        return line.getType() == TransactionType.NAVAN_FEE
                ? line.getMetadata().path("fee_kind").asText()
                : line.getType().name().toLowerCase(Locale.ROOT);
    }
}
