package com.study.payment.integration;

import com.study.payment.domain.Payment;
import com.study.payment.domain.PaymentStatus;
import com.study.payment.domain.Product;
import com.study.payment.dto.auth.LoginRequest;
import com.study.payment.dto.auth.RegisterRequest;
import com.study.payment.dto.payment.PaymentCancelRequest;
import com.study.payment.dto.payment.PaymentCreateRequest;
import com.study.payment.external.portone.PortOneCancelRequest;
import com.study.payment.external.portone.PortOneClient;
import com.study.payment.external.portone.PortOnePaymentResponse;
import com.study.payment.repository.PaymentRepository;
import com.study.payment.repository.ProductRepository;
import com.study.payment.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@Transactional
class EndToEndPaymentFlowTest {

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
    @DisplayName("End-to-end: User registers, logs in, creates payment, and confirms payment")
    void testFullPaymentFlowFromRegistrationToConfirmation() throws Exception {
        // Step 1: Register a new user
        RegisterRequest registerRequest = new RegisterRequest("e2euser", "password123");
        MvcResult registerResult = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registerRequest)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isNotEmpty())
            .andExpect(jsonPath("$.username").value("e2euser"))
            .andReturn();

        String registerResponse = registerResult.getResponse().getContentAsString();
        String registrationToken = objectMapper.readTree(registerResponse).get("token").asText();

        // Step 2: Login with the registered user
        LoginRequest loginRequest = new LoginRequest("e2euser", "password123");
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginRequest)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isNotEmpty())
            .andReturn();

        String loginResponse = loginResult.getResponse().getContentAsString();
        String jwtToken = objectMapper.readTree(loginResponse).get("token").asText();

        // Step 3: Create a product
        Product product = productRepository.save(
            Product.create("E2E Test Product", new BigDecimal("30000"), "End-to-end test product", 5)
        );

        // Step 4: Create a payment
        PaymentCreateRequest paymentRequest = new PaymentCreateRequest(product.getId());
        MvcResult paymentResult = mockMvc.perform(post("/api/v1/payments")
                .header("Authorization", "Bearer " + jwtToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(paymentRequest)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andExpect(jsonPath("$.productName").value("E2E Test Product"))
            .andExpect(jsonPath("$.amount").value(30000))
            .andReturn();

        String paymentResponse = paymentResult.getResponse().getContentAsString();
        Long paymentId = objectMapper.readTree(paymentResponse).get("id").asLong();

        // Step 5: Process the payment (simulate PortOne callback)
        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        String portonePaymentId = "portone-e2e-test-123";
        Payment processedPayment = payment.process(portonePaymentId);
        paymentRepository.save(processedPayment);

        // Step 6: Mock PortOne API response for confirmation
        PortOnePaymentResponse mockPortOneResponse = createMockPaidResponse(portonePaymentId);
        when(portOneClient.getPayment(portonePaymentId)).thenReturn(mockPortOneResponse);

        // Step 7: Confirm the payment
        mockMvc.perform(post("/api/v1/payments/" + paymentId + "/confirm")
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("APPROVED"));

        // Verify final state
        Payment confirmedPayment = paymentRepository.findById(paymentId).orElseThrow();
        assertThat(confirmedPayment.getStatus()).isEqualTo(PaymentStatus.APPROVED);

        Product updatedProduct = productRepository.findById(product.getId()).orElseThrow();
        assertThat(updatedProduct.getStock()).isEqualTo(4); // Stock decreased by 1
    }

    @Test
    @DisplayName("End-to-end: Payment cancellation with PortOne API call")
    void testPaymentCancellationWithPortOneApiCall() throws Exception {
        // Step 1: Register and get token
        RegisterRequest registerRequest = new RegisterRequest("canceluser", "password123");
        MvcResult registerResult = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registerRequest)))
            .andExpect(status().isOk())
            .andReturn();

        String registerResponse = registerResult.getResponse().getContentAsString();
        String jwtToken = objectMapper.readTree(registerResponse).get("token").asText();

        // Step 2: Create product and payment
        Product product = productRepository.save(
            Product.create("Cancel Test Product", new BigDecimal("25000"), "Test product for cancellation", 10)
        );

        PaymentCreateRequest paymentRequest = new PaymentCreateRequest(product.getId());
        MvcResult paymentResult = mockMvc.perform(post("/api/v1/payments")
                .header("Authorization", "Bearer " + jwtToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(paymentRequest)))
            .andExpect(status().isCreated())
            .andReturn();

        String paymentResponse = paymentResult.getResponse().getContentAsString();
        Long paymentId = objectMapper.readTree(paymentResponse).get("id").asLong();

        // Step 3: Process the payment (simulate it's being processed by PortOne)
        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        String portonePaymentId = "portone-cancel-test-456";
        Payment processedPayment = payment.process(portonePaymentId);
        paymentRepository.save(processedPayment);

        // Step 4: Mock PortOne cancel API
        PortOnePaymentResponse mockCancelResponse = createMockCancelledResponse(portonePaymentId);
        when(portOneClient.cancelPayment(anyString(), any(PortOneCancelRequest.class)))
            .thenReturn(mockCancelResponse);

        // Step 5: Cancel the payment
        PaymentCancelRequest cancelRequest = new PaymentCancelRequest("User changed mind");
        mockMvc.perform(post("/api/v1/payments/" + paymentId + "/cancel")
                .header("Authorization", "Bearer " + jwtToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(cancelRequest)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));

        // Verify PortOne cancel API was called
        verify(portOneClient).cancelPayment(anyString(), any(PortOneCancelRequest.class));

        // Verify payment state
        Payment cancelledPayment = paymentRepository.findById(paymentId).orElseThrow();
        assertThat(cancelledPayment.getStatus()).isEqualTo(PaymentStatus.CANCELLED);
    }

    @Test
    @DisplayName("Edge case: Payment for product with zero stock should fail")
    void testPaymentForProductWithZeroStock() throws Exception {
        // Step 1: Register and get token
        RegisterRequest registerRequest = new RegisterRequest("zeroStockUser", "password123");
        MvcResult registerResult = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registerRequest)))
            .andExpect(status().isOk())
            .andReturn();

        String registerResponse = registerResult.getResponse().getContentAsString();
        String jwtToken = objectMapper.readTree(registerResponse).get("token").asText();

        // Step 2: Create product with zero stock
        Product product = productRepository.save(
            Product.create("Zero Stock Product", new BigDecimal("15000"), "Product with no stock", 0)
        );

        // Step 3: Attempt to create payment - should fail
        PaymentCreateRequest paymentRequest = new PaymentCreateRequest(product.getId());
        mockMvc.perform(post("/api/v1/payments")
                .header("Authorization", "Bearer " + jwtToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(paymentRequest)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        // Verify no payment was created
        assertThat(paymentRepository.count()).isEqualTo(0);
    }

    /**
     * Creates a mock PortOne payment response for a successful (PAID) payment.
     * Record order: status, id, transactionId, merchantId, storeId, method, channel,
     *               version, requestedAt, updatedAt, statusChangedAt, orderName,
     *               amount, currency, customer, paidAt, pgTxId
     */
    private PortOnePaymentResponse createMockPaidResponse(String paymentId) {
        PortOnePaymentResponse.Amount amount = new PortOnePaymentResponse.Amount(
            new BigDecimal("30000"),
            BigDecimal.ZERO,
            new BigDecimal("3000"),
            new BigDecimal("27000"),
            BigDecimal.ZERO,
            new BigDecimal("30000"),
            BigDecimal.ZERO,
            BigDecimal.ZERO
        );

        return new PortOnePaymentResponse(
            "PAID",                     // status
            paymentId,                  // id
            "tx-" + paymentId,          // transactionId
            "merchant-001",             // merchantId
            "store-001",                // storeId
            null,                       // method
            null,                       // channel
            "v2",                       // version
            null,                       // requestedAt
            null,                       // updatedAt
            null,                       // statusChangedAt
            "Test Order",               // orderName
            amount,                     // amount
            "KRW",                      // currency
            null,                       // customer
            "2024-01-19T10:30:00+09:00", // paidAt
            "pg-tx-123"                 // pgTxId
        );
    }

    /**
     * Creates a mock PortOne payment response for a cancelled payment.
     */
    private PortOnePaymentResponse createMockCancelledResponse(String paymentId) {
        PortOnePaymentResponse.Amount amount = new PortOnePaymentResponse.Amount(
            new BigDecimal("25000"),
            BigDecimal.ZERO,
            new BigDecimal("2500"),
            new BigDecimal("22500"),
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            new BigDecimal("25000"),
            BigDecimal.ZERO
        );

        return new PortOnePaymentResponse(
            "CANCELLED",                // status
            paymentId,                  // id
            "tx-" + paymentId,          // transactionId
            "merchant-001",             // merchantId
            "store-001",                // storeId
            null,                       // method
            null,                       // channel
            "v2",                       // version
            null,                       // requestedAt
            null,                       // updatedAt
            null,                       // statusChangedAt
            "Cancelled Order",          // orderName
            amount,                     // amount
            "KRW",                      // currency
            null,                       // customer
            null,                       // paidAt
            "pg-tx-456"                 // pgTxId
        );
    }
}
