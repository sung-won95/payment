package com.study.payment.exception;

import com.study.payment.domain.PaymentStatus;

public class InvalidStatusTransitionException extends RuntimeException {
    
    public InvalidStatusTransitionException(PaymentStatus current, PaymentStatus target) {
        super("잘못된 상태 전환: " + current + "에서 " + target + "로");
    }
}
