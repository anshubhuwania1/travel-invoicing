package com.navan.travel.model;

import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/** Carrier or merchant fee charged on a transaction. */
@Embeddable
public record FeeLine(String name, BigDecimal amount) {
}
