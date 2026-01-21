package com.study.payment.integration;

import com.study.payment.domain.Payment;
import com.study.payment.domain.PaymentStatus;
import com.study.payment.domain.Product;
import com.study.payment.domain.Role;
import com.study.payment.domain.User;
import com.study.payment.dto.payment.PaymentCreateRequest;
import com.study.payment.exception.PortOneApiException;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@Transactional
class AdditionalStrategicTest {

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

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
            .webAppContextSetup(webApplicationContext)
            .apply(springSecurity())
            .build();

        paymentRepository.deleteAll();
        productRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("통합: PortOne API가 오류를 반환할 때 결제 확인은 실패해야 함")
    void testPaymentConfirmationFailsOnPortOneError() throws Exception {
        // Given: A user with a payment in PROCESSING state
        User user = userRepository.save(
            User.create("portoneErrorUser", passwordEncoder.encode("password123"), Role.USER)
        );
        String jwtToken = jwtTokenProvider.generateToken(user);

        Product product = productRepository.save(
            Product.create("Error Test Product", new BigDecimal("25000"), "Test", 10)
        );

        Payment payment = Payment.create(user.getId(), product.getId(), product.getPrice());
        Payment processedPayment = payment.process("portone-error-test");
        Payment savedPayment = paymentRepository.save(processedPayment);

        // Mock PortOne API to throw an error
        when(portOneClient.getPayment(anyString()))
            .thenThrow(new PortOneApiException("PAYMENT_NOT_FOUND", "Payment not found", HttpStatus.NOT_FOUND));

        // When: Confirming the payment
        mockMvc.perform(post("/api/v1/payments/" + savedPayment.getId() + "/confirm")
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.code").value("PORTONE_API_ERROR"));
    }

    @Test
    @DisplayName("통합: PortOne이 PAID가 아닌 상태를 반환할 때 결제 확인은 실패해야 함")
    void testPaymentConfirmationFailsForUnpaidPortOneStatus() throws Exception {
        // Given: A user with a payment in PROCESSING state
        User user = userRepository.save(
            User.create("unpaidStatusUser", passwordEncoder.encode("password123"), Role.USER)
        );
        String jwtToken = jwtTokenProvider.generateToken(user);

        Product product = productRepository.save(
            Product.create("Unpaid Test Product", new BigDecimal("30000"), "Test", 10)
        );

        Payment payment = Payment.create(user.getId(), product.getId(), product.getPrice());
        Payment processedPayment = payment.process("portone-unpaid-test");
        Payment savedPayment = paymentRepository.save(processedPayment);

        // Mock PortOne API to return FAILED status
        PortOnePaymentResponse mockResponse = createMockFailedResponse("portone-unpaid-test");
        when(portOneClient.getPayment(anyString())).thenReturn(mockResponse);

        // When: Confirming the payment
        mockMvc.perform(post("/api/v1/payments/" + savedPayment.getId() + "/confirm")
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("FAILED"));

        // Verify payment is marked as FAILED
        Payment failedPayment = paymentRepository.findById(savedPayment.getId()).orElseThrow();
        assertThat(failedPayment.getStatus()).isEqualTo(PaymentStatus.FAILED);
    }

    @Test
    @DisplayName("통합: 재고 감소 검증을 포함한 완전한 결제 흐름")
    void testFullPaymentFlowWithStockDecrease() throws Exception {
        // Given: Setup user, product, and mock
        User user = userRepository.save(
            User.create("stockDecreaseUser", passwordEncoder.encode("password123"), Role.USER)
        );
        String jwtToken = jwtTokenProvider.generateToken(user);

        Product product = productRepository.save(
            Product.create("Stock Decrease Product", new BigDecimal("45000"), "Test", 10)
        );

        int initialStock = product.getStock();

        // Step 1: Create payment
        PaymentCreateRequest createRequest = new PaymentCreateRequest(product.getId());
        MvcResult createResult = mockMvc.perform(post("/api/v1/payments")
                .header("Authorization", "Bearer " + jwtToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(createRequest)))
            .andExpect(status().isCreated())
            .andReturn();

        String createResponse = createResult.getResponse().getContentAsString();
        Long paymentId = objectMapper.readTree(createResponse).get("id").asLong();

        // Step 2: Process the payment
        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        String portonePaymentId = "portone-stock-test-123";
        Payment processedPayment = payment.process(portonePaymentId);
        paymentRepository.save(processedPayment);

        // Step 3: Mock PortOne and confirm
        PortOnePaymentResponse mockResponse = createMockPaidResponse(portonePaymentId);
        when(portOneClient.getPayment(portonePaymentId)).thenReturn(mockResponse);

        mockMvc.perform(post("/api/v1/payments/" + paymentId + "/confirm")
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("APPROVED"));

        // Verify stock was decreased
        Product updatedProduct = productRepository.findById(product.getId()).orElseThrow();
        assertThat(updatedProduct.getStock()).isEqualTo(initialStock - 1);
    }

    @Test
    @DisplayName("통합: 결제 조회는 올바른 상품명을 반환해야 함")
    void testPaymentRetrievalIncludesProductName() throws Exception {
        // Given: A user with a payment
        User user = userRepository.save(
            User.create("retrievalUser", passwordEncoder.encode("password123"), Role.USER)
        );
        String jwtToken = jwtTokenProvider.generateToken(user);

        Product product = productRepository.save(
            Product.create("Named Product For Retrieval", new BigDecimal("55000"), "Test Description", 20)
        );

        Payment payment = Payment.create(user.getId(), product.getId(), product.getPrice());
        Payment savedPayment = paymentRepository.save(payment);

        // When: Retrieving the payment
        mockMvc.perform(get("/api/v1/payments/" + savedPayment.getId())
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.productName").value("Named Product For Retrieval"))
            .andExpect(jsonPath("$.amount").value(55000));
    }

    @Test
    @DisplayName("통합: 사용자는 자신의 결제 내역을 볼 수 있어야 함")
    void testUserCanViewOwnPaymentHistory() throws Exception {
        // Given: A user with multiple payments
        User user = userRepository.save(
            User.create("historyUser", passwordEncoder.encode("password123"), Role.USER)
        );
        String jwtToken = jwtTokenProvider.generateToken(user);

        Product product1 = productRepository.save(
            Product.create("History Product 1", new BigDecimal("10000"), "Test", 10)
        );
        Product product2 = productRepository.save(
            Product.create("History Product 2", new BigDecimal("20000"), "Test", 10)
        );

        paymentRepository.save(Payment.create(user.getId(), product1.getId(), product1.getPrice()));
        paymentRepository.save(Payment.create(user.getId(), product2.getId(), product2.getPrice()));

        // Create another user with a payment (should not be visible)
        User otherUser = userRepository.save(
            User.create("otherHistoryUser", passwordEncoder.encode("password123"), Role.USER)
        );
        paymentRepository.save(Payment.create(otherUser.getId(), product1.getId(), product1.getPrice()));

        // When: Getting payment history
        mockMvc.perform(get("/api/v1/payments")
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    @DisplayName("통합: 결제를 찾을 수 없을 때 404를 반환해야 함")
    void testPaymentNotFoundReturns404() throws Exception {
        // Given: A user
        User user = userRepository.save(
            User.create("notFoundUser", passwordEncoder.encode("password123"), Role.USER)
        );
        String jwtToken = jwtTokenProvider.generateToken(user);

        // When: Trying to get non-existent payment
        mockMvc.perform(get("/api/v1/payments/99999")
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("PAYMENT_NOT_FOUND"));
    }

    private PortOnePaymentResponse createMockPaidResponse(String paymentId) {
        PortOnePaymentResponse.Amount amount = new PortOnePaymentResponse.Amount(
            new BigDecimal("45000"),
            BigDecimal.ZERO,
            new BigDecimal("4500"),
            new BigDecimal("40500"),
            BigDecimal.ZERO,
            new BigDecimal("45000"),
            BigDecimal.ZERO,
            BigDecimal.ZERO
        );

        return new PortOnePaymentResponse(
            "PAID",
            paymentId,
            "tx-" + paymentId,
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

    private PortOnePaymentResponse createMockFailedResponse(String paymentId) {
        PortOnePaymentResponse.Amount amount = new PortOnePaymentResponse.Amount(
            new BigDecimal("30000"),
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO
        );

        return new PortOnePaymentResponse(
            "FAILED",
            paymentId,
            null,
            "merchant-001",
            "store-001",
            null,
            null,
            "v2",
            null,
            null,
            null,
            "Failed Order",
            amount,
            "KRW",
            null,
            null,
            null
        );
    }
}
