package com.study.payment.domain;

import com.study.payment.exception.InvalidStatusTransitionException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Getter
@NoArgsConstructor
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "portone_payment_id", length = 100)
    private String portonePaymentId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    private Payment(Long userId, Long productId, BigDecimal amount, PaymentStatus status, String portonePaymentId) {
        this.userId = userId;
        this.productId = productId;
        this.amount = amount;
        this.status = status;
        this.portonePaymentId = portonePaymentId;
    }

    public static Payment create(Long userId, Long productId, BigDecimal amount) {
        if (userId == null || productId == null || amount == null) {
            throw new IllegalArgumentException("userId, productId, amount는 null일 수 없습니다");
        }
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("금액은 0보다 커야 합니다");
        }
        
        return new Payment(userId, productId, amount, PaymentStatus.PROCESSING, null);
    }

    public Payment process(String portonePaymentId) {
        if (portonePaymentId == null || portonePaymentId.isBlank()) {
            throw new IllegalArgumentException("PortOne 결제 ID는 null이거나 공백일 수 없습니다");
        }
        
        validateTransition(PaymentStatus.PROCESSING);
        
        Payment updated = new Payment(this.userId, this.productId, this.amount, PaymentStatus.PROCESSING, portonePaymentId);
        updated.id = this.id;
        updated.createdAt = this.createdAt;
        updated.updatedAt = LocalDateTime.now();
        return updated;
    }

    public Payment approve() {
        validateTransition(PaymentStatus.APPROVED);
        
        Payment updated = new Payment(this.userId, this.productId, this.amount, PaymentStatus.APPROVED, this.portonePaymentId);
        updated.id = this.id;
        updated.createdAt = this.createdAt;
        updated.updatedAt = LocalDateTime.now();
        return updated;
    }

    public Payment fail() {
        validateTransition(PaymentStatus.FAILED);
        
        Payment updated = new Payment(this.userId, this.productId, this.amount, PaymentStatus.FAILED, this.portonePaymentId);
        updated.id = this.id;
        updated.createdAt = this.createdAt;
        updated.updatedAt = LocalDateTime.now();
        return updated;
    }

    public Payment cancel() {
        validateTransition(PaymentStatus.CANCELLED);
        
        Payment updated = new Payment(this.userId, this.productId, this.amount, PaymentStatus.CANCELLED, this.portonePaymentId);
        updated.id = this.id;
        updated.createdAt = this.createdAt;
        updated.updatedAt = LocalDateTime.now();
        return updated;
    }

    private void validateTransition(PaymentStatus targetStatus) {
        if (!this.status.canTransitionTo(targetStatus)) {
            throw new InvalidStatusTransitionException(this.status, targetStatus);
        }
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

}
