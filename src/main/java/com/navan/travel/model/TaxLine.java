package com.navan.travel.model;

import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/** Government/VAT-style tax. {@code rate} is null for flat amounts such as an airport tax. */
@Embeddable
public record TaxLine(String name, BigDecimal rate, BigDecimal amount) {

    /** The database returns 0.07 as 0.070000; stripping makes them equal, so rollups can group by rate. */
    public TaxLine {
        rate = rate == null ? null : rate.stripTrailingZeros();
    }
}
