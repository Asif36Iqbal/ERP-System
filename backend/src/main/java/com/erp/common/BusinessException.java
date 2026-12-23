package com.erp.common;

/** A request that is well formed but breaks a business rule. The message is shown to the user. */
public class BusinessException extends RuntimeException {
    public BusinessException(String message) {
        super(message);
    }

    public static void check(boolean condition, String message) {
        if (!condition) throw new BusinessException(message);
    }
}
