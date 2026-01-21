package com.study.payment.dto.payment;

import jakarta.validation.constraints.NotBlank;

public record PaymentCancelRequest(
        @NotBlank(message = "취소 사유는 필수입니다")
        String reason
) {
}
