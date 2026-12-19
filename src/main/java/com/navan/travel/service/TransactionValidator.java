package com.navan.travel.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.navan.travel.dto.FeeLineDto;
import com.navan.travel.dto.Money;
import com.navan.travel.dto.TaxLineDto;
import com.navan.travel.dto.metadata.TransactionMetadata;
import com.navan.travel.exception.InvalidRequestException;
import com.navan.travel.model.TransactionType;
import com.navan.travel.util.ValidationMessages;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;

/** Rules that depend on more than one field, so annotations on the request cannot express them. */
@Component
class TransactionValidator {

    private final MetadataReader metadataReader;
    private final Validator validator;

    TransactionValidator(MetadataReader metadataReader, Validator validator) {
        this.metadataReader = metadataReader;
        this.validator = validator;
    }

    /** Null arguments are skipped: a PATCH only supplies some of them. */
    void requireAmountsFit(String currency, BigDecimal total, List<TaxLineDto> taxes, List<FeeLineDto> fees) {
        requireFits(currency, "total", total);
        if (taxes != null) {
            taxes.forEach(tax -> requireFits(currency, "tax_lines amount", tax.amount()));
        }
        if (fees != null) {
            fees.forEach(fee -> requireFits(currency, "fee_lines amount", fee.amount()));
        }
    }

    private static void requireFits(String currency, String field, BigDecimal amount) {
        if (amount != null && !Money.fits(amount, currency)) {
            throw new InvalidRequestException(field + " has more decimals than " + currency + " allows");
        }
    }

    /** Checks metadata against the typed record for {@code type}. Extra fields are allowed and kept. */
    void requireValidMetadata(TransactionType type, String currency, JsonNode metadata) {
        TransactionMetadata typed = metadataReader.read(type, metadata);
        String problems = ValidationMessages.describe(validator.validate(typed), "metadata.");
        if (!problems.isEmpty()) {
            throw new InvalidRequestException(problems);
        }
        typed.amounts().forEach(amount -> requireFits(currency, "metadata amount", amount));
    }
}
