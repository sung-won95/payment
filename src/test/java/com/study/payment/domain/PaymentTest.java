package com.study.payment.domain;

import com.study.payment.exception.InvalidStatusTransitionException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.*;

class PaymentTest {

    @Test
    @DisplayName("Payment.create()는 유효한 파라미터와 PENDING 상태로 결제를 생성해야 함")
    void testPaymentCreate() {
        // given
        Long userId = 1L;
        Long productId = 100L;
        BigDecimal amount = new BigDecimal("10000");

        // when
        Payment payment = Payment.create(userId, productId, amount);

        // then
        assertThat(payment).isNotNull();
        assertThat(payment.getUserId()).isEqualTo(userId);
        assertThat(payment.getProductId()).isEqualTo(productId);
        assertThat(payment.getAmount()).isEqualByComparingTo(amount);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getPortonePaymentId()).isNull();
    }

    @Test
    @DisplayName("Payment.create()는 파라미터가 null일 때 예외를 발생시켜야 함")
    void testPaymentCreateWithNullParameters() {
        // given
        Long userId = 1L;
        Long productId = 100L;
        BigDecimal amount = new BigDecimal("10000");

        // when & then
        assertThatThrownBy(() -> Payment.create(null, productId, amount))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("null일 수 없습니다");

        assertThatThrownBy(() -> Payment.create(userId, null, amount))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("null일 수 없습니다");

        assertThatThrownBy(() -> Payment.create(userId, productId, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("null일 수 없습니다");
    }

    @Test
    @DisplayName("Payment.create()는 금액이 0이거나 음수일 때 예외를 발생시켜야 함")
    void testPaymentCreateWithInvalidAmount() {
        // given
        Long userId = 1L;
        Long productId = 100L;

        // when & then
        assertThatThrownBy(() -> Payment.create(userId, productId, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("금액은 0보다 커야 합니다");

        assertThatThrownBy(() -> Payment.create(userId, productId, new BigDecimal("-100")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("금액은 0보다 커야 합니다");
    }

    @Test
    @DisplayName("PENDING에서 PROCESSING으로의 상태 전환은 성공해야 함")
    void testStatusTransitionPendingToProcessing() {
        // given
        Payment payment = Payment.create(1L, 100L, new BigDecimal("10000"));
        String portonePaymentId = "portone-12345";

        // when
        Payment processed = payment.process(portonePaymentId);

        // then
        assertThat(processed.getStatus()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(processed.getPortonePaymentId()).isEqualTo(portonePaymentId);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING); // 원본은 변경되지 않음
    }

    @Test
    @DisplayName("잘못된 상태 전환은 InvalidStatusTransitionException을 발생시켜야 함")
    void testInvalidStatusTransition() {
        // given
        Payment payment = Payment.create(1L, 100L, new BigDecimal("10000"));

        // when & then - PENDING은 APPROVED로 직접 전환할 수 없음
        assertThatThrownBy(() -> payment.approve())
                .isInstanceOf(InvalidStatusTransitionException.class)
                .hasMessageContaining("잘못된 상태 전환: PENDING에서 APPROVED로");
    }

    @Test
    @DisplayName("Payment.cancel()은 PENDING 상태에서 동작해야 함")
    void testCancelFromPending() {
        // given
        Payment payment = Payment.create(1L, 100L, new BigDecimal("10000"));

        // when
        Payment cancelled = payment.cancel();

        // then
        assertThat(cancelled.getStatus()).isEqualTo(PaymentStatus.CANCELLED);
    }

    @Test
    @DisplayName("Payment.cancel()은 PROCESSING 상태에서 동작해야 함")
    void testCancelFromProcessing() {
        // given
        Payment payment = Payment.create(1L, 100L, new BigDecimal("10000"));
        Payment processing = payment.process("portone-12345");

        // when
        Payment cancelled = processing.cancel();

        // then
        assertThat(cancelled.getStatus()).isEqualTo(PaymentStatus.CANCELLED);
    }

    @Test
    @DisplayName("Payment.cancel()은 APPROVED 상태(최종 상태)에서 동작하지 않아야 함")
    void testCancelFromApproved() {
        // given
        Payment payment = Payment.create(1L, 100L, new BigDecimal("10000"));
        Payment processing = payment.process("portone-12345");
        Payment approved = processing.approve();

        // when & then
        assertThatThrownBy(() -> approved.cancel())
                .isInstanceOf(InvalidStatusTransitionException.class)
                .hasMessageContaining("잘못된 상태 전환: APPROVED에서 CANCELLED로");
    }

    @Test
    @DisplayName("portonePaymentId는 process() 동안 올바르게 설정되어야 함")
    void testPortonePaymentIdSetCorrectly() {
        // given
        Payment payment = Payment.create(1L, 100L, new BigDecimal("10000"));
        String portonePaymentId = "portone-test-id-12345";

        // when
        Payment processed = payment.process(portonePaymentId);

        // then
        assertThat(processed.getPortonePaymentId()).isEqualTo(portonePaymentId);
    }

    @Test
    @DisplayName("process()는 portonePaymentId가 null이거나 공백일 때 예외를 발생시켜야 함")
    void testProcessWithInvalidPortonePaymentId() {
        // given
        Payment payment = Payment.create(1L, 100L, new BigDecimal("10000"));

        // when & then
        assertThatThrownBy(() -> payment.process(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PortOne 결제 ID는 null이거나 공백일 수 없습니다");

        assertThatThrownBy(() -> payment.process(""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PortOne 결제 ID는 null이거나 공백일 수 없습니다");

        assertThatThrownBy(() -> payment.process("   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PortOne 결제 ID는 null이거나 공백일 수 없습니다");
    }

    @Test
    @DisplayName("완전한 결제 흐름: PENDING -> PROCESSING -> APPROVED")
    void testCompletePaymentFlow() {
        // given
        Payment payment = Payment.create(1L, 100L, new BigDecimal("10000"));

        // when
        Payment processing = payment.process("portone-12345");
        Payment approved = processing.approve();

        // then
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(processing.getStatus()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(approved.getStatus()).isEqualTo(PaymentStatus.APPROVED);
    }

    @Test
    @DisplayName("실패한 결제 흐름: PENDING -> PROCESSING -> FAILED")
    void testPaymentFlowWithFailure() {
        // given
        Payment payment = Payment.create(1L, 100L, new BigDecimal("10000"));

        // when
        Payment processing = payment.process("portone-12345");
        Payment failed = processing.fail();

        // then
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(processing.getStatus()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(failed.getStatus()).isEqualTo(PaymentStatus.FAILED);
    }
}
