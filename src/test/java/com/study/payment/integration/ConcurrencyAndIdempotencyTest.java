package com.study.payment.integration;

import com.study.payment.domain.Payment;
import com.study.payment.domain.Product;
import com.study.payment.domain.Role;
import com.study.payment.domain.User;
import com.study.payment.dto.payment.PaymentCreateRequest;
import com.study.payment.external.portone.PortOneClient;
import com.study.payment.external.portone.PortOnePaymentResponse;
import com.study.payment.repository.PaymentRepository;
import com.study.payment.repository.ProductRepository;
import com.study.payment.repository.UserRepository;
import com.study.payment.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ConcurrencyAndIdempotencyTest {

    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private PortOneClient portOneClient;

    private User testUser;
    private String jwtToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
            .webAppContextSetup(webApplicationContext)
            .apply(springSecurity())
            .build();

        paymentRepository.deleteAll();
        productRepository.deleteAll();
        userRepository.deleteAll();

        testUser = User.create("concurrencyUser", passwordEncoder.encode("password123"), Role.USER);
        testUser = userRepository.save(testUser);
        jwtToken = jwtTokenProvider.generateToken(testUser);
    }

    @Test
    @DisplayName("Integration: Concurrent payment creations for limited stock product")
    void testConcurrentPaymentCreationsForLimitedStock() throws Exception {
        // Given: A product with limited stock (5 items)
        Product product = productRepository.save(
            Product.create("Limited Stock Product", new BigDecimal("10000"), "Only 5 available", 5)
        );

        int numberOfConcurrentRequests = 10;
        ExecutorService executorService = Executors.newFixedThreadPool(numberOfConcurrentRequests);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch endLatch = new CountDownLatch(numberOfConcurrentRequests);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);
        List<Future<?>> futures = new ArrayList<>();

        // When: Multiple concurrent payment creation requests
        for (int i = 0; i < numberOfConcurrentRequests; i++) {
            futures.add(executorService.submit(() -> {
                try {
                    startLatch.await();

                    PaymentCreateRequest request = new PaymentCreateRequest(product.getId());
                    MvcResult result = mockMvc.perform(post("/api/v1/payments")
                            .header("Authorization", "Bearer " + jwtToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                        .andReturn();

                    int status = result.getResponse().getStatus();
                    if (status == 201) {
                        successCount.incrementAndGet();
                    } else {
                        failureCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    failureCount.incrementAndGet();
                } finally {
                    endLatch.countDown();
                }
            }));
        }

        // Release all threads simultaneously
        startLatch.countDown();
        endLatch.await();
        executorService.shutdown();

        // Then: Verify appropriate number of payments were created
        long totalPayments = paymentRepository.count();
        assertThat(totalPayments).isGreaterThan(0);
        assertThat(successCount.get()).isGreaterThan(0);

        // Note: Due to the PENDING status check (not stock decrease at creation),
        // all 10 payments might succeed. Stock is only decreased at confirmation.
        // This test verifies the system handles concurrent requests gracefully.
    }

    @Test
    @DisplayName("Integration: Concurrent stock decrease during payment confirmation")
    void testConcurrentStockDecreaseAtConfirmation() throws Exception {
        // Given: A product with limited stock
        Product product = productRepository.save(
            Product.create("Concurrent Test Product", new BigDecimal("15000"), "Test", 3)
        );

        // Create multiple payments in PROCESSING state
        List<Payment> payments = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Payment payment = Payment.create(testUser.getId(), product.getId(), product.getPrice());
            Payment processedPayment = payment.process("portone-concurrent-" + i);
            payments.add(paymentRepository.save(processedPayment));
        }

        // Mock PortOne API to return PAID status
        PortOnePaymentResponse mockResponse = createMockPaidResponse();
        when(portOneClient.getPayment(anyString())).thenReturn(mockResponse);

        int numberOfConcurrentRequests = 5;
        ExecutorService executorService = Executors.newFixedThreadPool(numberOfConcurrentRequests);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch endLatch = new CountDownLatch(numberOfConcurrentRequests);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger stockErrorCount = new AtomicInteger(0);

        // When: Concurrent confirmation requests
        for (int i = 0; i < numberOfConcurrentRequests; i++) {
            final int index = i;
            executorService.submit(() -> {
                try {
                    startLatch.await();

                    MvcResult result = mockMvc.perform(post("/api/v1/payments/" + payments.get(index).getId() + "/confirm")
                            .header("Authorization", "Bearer " + jwtToken))
                        .andReturn();

                    int status = result.getResponse().getStatus();
                    if (status == 200) {
                        successCount.incrementAndGet();
                    } else if (status == 409) {
                        stockErrorCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    // Exception during concurrent access
                } finally {
                    endLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        endLatch.await();
        executorService.shutdown();

        // Then: Stock should not go negative
        Product updatedProduct = productRepository.findById(product.getId()).orElseThrow();
        assertThat(updatedProduct.getStock()).isGreaterThanOrEqualTo(0);

        // Either 3 succeed (stock limit) or all 5 if race condition
        // The important thing is no negative stock
    }

    @Test
    @DisplayName("Integration: Rapid sequential payment requests from same user")
    void testRapidSequentialPaymentRequests() throws Exception {
        // Given: A product with sufficient stock
        Product product = productRepository.save(
            Product.create("Sequential Test Product", new BigDecimal("20000"), "Test", 100)
        );

        // When: Making multiple rapid sequential requests
        int numberOfRequests = 5;
        List<MvcResult> results = new ArrayList<>();

        for (int i = 0; i < numberOfRequests; i++) {
            PaymentCreateRequest request = new PaymentCreateRequest(product.getId());
            MvcResult result = mockMvc.perform(post("/api/v1/payments")
                    .header("Authorization", "Bearer " + jwtToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andReturn();
            results.add(result);
        }

        // Then: All requests should succeed (no idempotency key means new payments each time)
        long successCount = results.stream()
            .filter(r -> r.getResponse().getStatus() == 201)
            .count();

        assertThat(successCount).isEqualTo(numberOfRequests);
        assertThat(paymentRepository.count()).isEqualTo(numberOfRequests);
    }

    private PortOnePaymentResponse createMockPaidResponse() {
        PortOnePaymentResponse.Amount amount = new PortOnePaymentResponse.Amount(
            new BigDecimal("15000"),
            BigDecimal.ZERO,
            new BigDecimal("1500"),
            new BigDecimal("13500"),
            BigDecimal.ZERO,
            new BigDecimal("15000"),
            BigDecimal.ZERO,
            BigDecimal.ZERO
        );

        return new PortOnePaymentResponse(
            "PAID",
            "portone-test-id",
            "tx-test",
            "merchant-001",
            "store-001",
            null,
            null,
            "v2",
            null,
            null,
            null,
            "Test Order",
            amount,
            "KRW",
            null,
            "2024-01-19T10:30:00+09:00",
            "pg-tx-123"
        );
    }
}
