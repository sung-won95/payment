package com.study.payment.exception;

public class PaymentOwnershipException extends RuntimeException {

    public PaymentOwnershipException(Long paymentId, Long userId) {
        super("Payment " + paymentId + " does not belong to user " + userId);
    }
}
