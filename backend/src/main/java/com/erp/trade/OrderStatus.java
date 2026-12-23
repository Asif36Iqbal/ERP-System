package com.erp.trade;

public enum OrderStatus {
    DRAFT,
    /** Accepted by the customer, or approved for sending to the supplier. */
    CONFIRMED,
    PARTIALLY_FULFILLED,
    /** Everything has been shipped or received. */
    FULFILLED,
    /** Ended early: the rest will not be delivered. */
    CLOSED,
    CANCELLED;

    public boolean open() {
        return this == CONFIRMED || this == PARTIALLY_FULFILLED;
    }
}
