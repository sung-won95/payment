package com.study.payment.service;

import com.study.payment.domain.Payment;
import com.study.payment.domain.PaymentStatus;
import com.study.payment.domain.Product;
import com.study.payment.dto.payment.PaymentCancelRequest;
import com.study.payment.dto.payment.PaymentCreateRequest;
import com.study.payment.dto.payment.PaymentResponse;
import com.study.payment.exception.InsufficientStockException;
import com.study.payment.exception.PaymentNotFoundException;
import com.study.payment.exception.PaymentOwnershipException;
import com.study.payment.exception.ProductNotFoundException;
import com.study.payment.external.portone.PortOneCancelRequest;
import com.study.payment.external.portone.PortOneClient;
import com.study.payment.external.portone.PortOnePaymentResponse;
import com.study.payment.repository.PaymentRepository;
import com.study.payment.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final ProductRepository productRepository;
    private final PortOneClient portOneClient;

    public PaymentService(PaymentRepository paymentRepository,
                          ProductRepository productRepository,
                          PortOneClient portOneClient) {
        this.paymentRepository = paymentRepository;
        this.productRepository = productRepository;
        this.portOneClient = portOneClient;
    }

    @Transactional
    public PaymentResponse initiatePayment(Long userId, PaymentCreateRequest request) {
        Product product = productRepository.findByIdWithLock(request.productId())
                .orElseThrow(() -> new ProductNotFoundException(request.productId()));

        if (product.getStock() <= 0) {
            throw new InsufficientStockException(product.getId(), product.getStock(), 1);
        }

        Payment payment = Payment.create(userId, product.getId(), product.getPrice());
        Payment savedPayment = paymentRepository.save(payment);

        return PaymentResponse.from(savedPayment, product.getName());
    }

    @Transactional
    public PaymentResponse confirmPayment(Long paymentId) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));

        if (payment.getPortonePaymentId() != null) {
            PortOnePaymentResponse portOneResponse = portOneClient.getPayment(payment.getPortonePaymentId());

            if (!portOneResponse.isPaid()) {
                Payment failedPayment = payment.fail();
                paymentRepository.save(failedPayment);

                Product product = productRepository.findById(failedPayment.getProductId())
                        .orElseThrow(() -> new ProductNotFoundException(failedPayment.getProductId()));

                return PaymentResponse.from(failedPayment, product.getName());
            }
        }

        Payment approvedPayment = payment.approve();
        Payment savedPayment = paymentRepository.save(approvedPayment);

        Product product = productRepository.findByIdWithLock(savedPayment.getProductId())
                .orElseThrow(() -> new ProductNotFoundException(savedPayment.getProductId()));

        if (product.getStock() <= 0) {
            throw new InsufficientStockException(product.getId(), product.getStock(), 1);
        }

        Product updatedProduct = product.decreaseStock(1);
        productRepository.save(updatedProduct);

        return PaymentResponse.from(savedPayment, product.getName());
    }

    @Transactional
    public PaymentResponse cancelPayment(Long userId, Long paymentId, PaymentCancelRequest request) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));

        if (!payment.getUserId().equals(userId)) {
            throw new PaymentOwnershipException(paymentId, userId);
        }

        if (payment.getStatus() == PaymentStatus.PROCESSING && payment.getPortonePaymentId() != null) {
            portOneClient.cancelPayment(
                    payment.getPortonePaymentId(),
                    PortOneCancelRequest.fullCancel(request.reason())
            );
        }

        Payment cancelledPayment = payment.cancel();
        Payment savedPayment = paymentRepository.save(cancelledPayment);

        Product product = productRepository.findById(savedPayment.getProductId())
                .orElseThrow(() -> new ProductNotFoundException(savedPayment.getProductId()));

        return PaymentResponse.from(savedPayment, product.getName());
    }

    public PaymentResponse getPayment(Long paymentId) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));

        Product product = productRepository.findById(payment.getProductId())
                .orElseThrow(() -> new ProductNotFoundException(payment.getProductId()));

        return PaymentResponse.from(payment, product.getName());
    }

    public List<PaymentResponse> getUserPayments(Long userId) {
        List<Payment> payments = paymentRepository.findByUserId(userId);

        return payments.stream()
                .map(payment -> {
                    Product product = productRepository.findById(payment.getProductId())
                            .orElse(null);
                    String productName = product != null ? product.getName() : "Unknown Product";
                    return PaymentResponse.from(payment, productName);
                })
                .collect(Collectors.toList());
    }
}
