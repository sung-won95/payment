package com.study.payment.dto.payment;

import jakarta.validation.constraints.NotNull;

public record PaymentCreateRequest(
        @NotNull(message = "상품 ID는 필수입니다")
        Long productId
) {
}
