package com.spiedopos.sales.domain.model;

public enum OrderStatus {
    PENDING,
    IN_PREPARATION,
    READY,
    DELIVERED,
    CANCELLED;

    public boolean canTransitionTo(OrderStatus newStatus) {
        if (this == CANCELLED || this == DELIVERED) {
            return false;
        }
        return switch (this) {
            case PENDING -> newStatus == IN_PREPARATION || newStatus == CANCELLED;
            case IN_PREPARATION -> newStatus == READY || newStatus == CANCELLED;
            case READY -> newStatus == DELIVERED || newStatus == CANCELLED;
            default -> false;
        };
    }
}
