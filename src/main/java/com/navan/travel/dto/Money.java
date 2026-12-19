package com.navan.travel.dto;

import java.math.BigDecimal;
import java.util.Currency;

/** The database stores 4 decimals; clients send and see the currency's own number (EUR 2, JPY 0). */
public final class Money {

    private Money() {
    }

    /** True if the amount has no more decimals than the currency allows. Checked before saving. */
    public static boolean fits(BigDecimal amount, String currency) {
        return amount.stripTrailingZeros().scale() <= decimals(currency);
    }

    /** 220.0000 becomes 220.00 for EUR. Throws rather than rounds, though {@link #fits} rules that out. */
    public static BigDecimal format(BigDecimal amount, String currency) {
        return amount.setScale(decimals(currency));
    }

    private static int decimals(String currency) {
        return Currency.getInstance(currency).getDefaultFractionDigits();
    }
}
