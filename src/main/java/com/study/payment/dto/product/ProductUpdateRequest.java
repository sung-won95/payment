package com.study.payment.dto.product;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

public record ProductUpdateRequest(
        String name,
        
        @Positive(message = "가격은 0보다 커야 합니다")
        BigDecimal price,
        
        String description,
        
        @PositiveOrZero(message = "재고는 0 이상이어야 합니다")
        Integer stock
) {
}
