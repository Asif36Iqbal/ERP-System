package com.erp.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Money {
    public static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal HUNDRED = new BigDecimal(100);

    private Money() {
    }

    public static BigDecimal round(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal net(BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPct) {
        BigDecimal factor = HUNDRED.subtract(discountPct).movePointLeft(2);
        return round(quantity.multiply(unitPrice).multiply(factor));
    }

    public static BigDecimal percent(BigDecimal amount, BigDecimal rate) {
        return round(amount.multiply(rate).movePointLeft(2));
    }

    /** value * numerator / denominator, rounded to cents. */
    public static BigDecimal prorate(BigDecimal value, BigDecimal numerator, BigDecimal denominator) {
        return value.multiply(numerator).divide(denominator, 2, RoundingMode.HALF_UP);
    }

    public static BigDecimal prorate(BigDecimal value, int numerator, int denominator) {
        return prorate(value, BigDecimal.valueOf(numerator), BigDecimal.valueOf(denominator));
    }

    public static BigDecimal orZero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** Plain number without trailing zeros, for messages. */
    public static String plain(BigDecimal v) {
        return v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }
}
