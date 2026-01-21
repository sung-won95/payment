package com.study.payment.domain;

import com.study.payment.exception.InvalidStatusTransitionException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.*;

class PaymentStatusTest {

    @Test
    @DisplayName("PENDING은 PROCESSING으로 전환할 수 있음")
    void testPendingToProcessing() {
        assertThat(PaymentStatus.PENDING.canTransitionTo(PaymentStatus.PROCESSING)).isTrue();
    }

    @Test
    @DisplayName("PENDING은 CANCELLED로 전환할 수 있음")
    void testPendingToCancelled() {
        assertThat(PaymentStatus.PENDING.canTransitionTo(PaymentStatus.CANCELLED)).isTrue();
    }

    @Test
    @DisplayName("PENDING은 APPROVED로 전환할 수 없음")
    void testPendingToApproved() {
        assertThat(PaymentStatus.PENDING.canTransitionTo(PaymentStatus.APPROVED)).isFalse();
    }

    @Test
    @DisplayName("PROCESSING은 APPROVED로 전환할 수 있음")
    void testProcessingToApproved() {
        assertThat(PaymentStatus.PROCESSING.canTransitionTo(PaymentStatus.APPROVED)).isTrue();
    }

    @Test
    @DisplayName("PROCESSING은 FAILED로 전환할 수 있음")
    void testProcessingToFailed() {
        assertThat(PaymentStatus.PROCESSING.canTransitionTo(PaymentStatus.FAILED)).isTrue();
    }

    @Test
    @DisplayName("PROCESSING은 CANCELLED로 전환할 수 있음")
    void testProcessingToCancelled() {
        assertThat(PaymentStatus.PROCESSING.canTransitionTo(PaymentStatus.CANCELLED)).isTrue();
    }

    @Test
    @DisplayName("APPROVED는 어떤 상태로도 전환할 수 없음(최종 상태)")
    void testApprovedIsTerminal() {
        assertThat(PaymentStatus.APPROVED.canTransitionTo(PaymentStatus.PROCESSING)).isFalse();
        assertThat(PaymentStatus.APPROVED.canTransitionTo(PaymentStatus.FAILED)).isFalse();
        assertThat(PaymentStatus.APPROVED.canTransitionTo(PaymentStatus.CANCELLED)).isFalse();
    }

    @Test
    @DisplayName("FAILED는 어떤 상태로도 전환할 수 없음(최종 상태)")
    void testFailedIsTerminal() {
        assertThat(PaymentStatus.FAILED.canTransitionTo(PaymentStatus.PROCESSING)).isFalse();
        assertThat(PaymentStatus.FAILED.canTransitionTo(PaymentStatus.APPROVED)).isFalse();
        assertThat(PaymentStatus.FAILED.canTransitionTo(PaymentStatus.CANCELLED)).isFalse();
    }

    @Test
    @DisplayName("CANCELLED는 어떤 상태로도 전환할 수 없음(최종 상태)")
    void testCancelledIsTerminal() {
        assertThat(PaymentStatus.CANCELLED.canTransitionTo(PaymentStatus.PROCESSING)).isFalse();
        assertThat(PaymentStatus.CANCELLED.canTransitionTo(PaymentStatus.APPROVED)).isFalse();
        assertThat(PaymentStatus.CANCELLED.canTransitionTo(PaymentStatus.FAILED)).isFalse();
    }
}
