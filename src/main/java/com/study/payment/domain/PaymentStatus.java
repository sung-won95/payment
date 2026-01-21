package com.study.payment.domain;

public enum PaymentStatus {
    PENDING,
    PROCESSING,
    APPROVED,
    FAILED,
    CANCELLED;

    public boolean canTransitionTo(PaymentStatus target) {
        if (target == null) {
            return false;
        }

        return switch (this) {
            case PENDING -> target == PROCESSING || target == CANCELLED;
            case PROCESSING -> target == APPROVED || target == FAILED || target == CANCELLED;
            case APPROVED, FAILED, CANCELLED -> false; // 최종 상태
        };
    }
}
