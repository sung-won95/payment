package com.study.payment.dto.payment;

import com.study.payment.domain.Payment;
import com.study.payment.domain.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentResponse(
        Long id,
        Long userId,
        Long productId,
        String productName,
        BigDecimal amount,
        PaymentStatus status,
        String portonePaymentId,
        LocalDateTime createdAt
) {
    public static PaymentResponse from(Payment payment, String productName) {
        return new PaymentResponse(
                payment.getId(),
                payment.getUserId(),
                payment.getProductId(),
                productName,
                payment.getAmount(),
                payment.getStatus(),
                payment.getPortonePaymentId(),
                payment.getCreatedAt()
        );
    }
}
