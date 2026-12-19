package com.navan.travel.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.navan.travel.model.TransactionType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.List;

public record CreateTransactionRequest(
        @NotNull TransactionType type,
        @NotBlank @Size(max = 255) String externalId,
        @NotNull Currency currency,
        @NotNull Instant occurredAt,
        @NotNull @PositiveOrZero @Digits(integer = 12, fraction = 4) BigDecimal total,
        @NotNull @Size(max = 100) List<@NotNull @Valid TaxLineDto> taxLines,
        @NotNull @Size(max = 100) List<@NotNull @Valid FeeLineDto> feeLines,
        @NotNull JsonNode metadata) {

    /** ISO 4217 also has codes that are not money, such as XXX ("no currency") and XAU (gold). */
    @AssertTrue(message = "currency must be a real currency such as EUR")
    public boolean isCurrencyReal() {
        return currency == null || currency.getDefaultFractionDigits() >= 0;
    }
}
