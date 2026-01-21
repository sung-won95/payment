package com.study.payment.controller;

import com.study.payment.domain.Payment;
import com.study.payment.domain.PaymentStatus;
import com.study.payment.domain.Product;
import com.study.payment.domain.User;
import com.study.payment.dto.auth.RegisterRequest;
import com.study.payment.dto.payment.PaymentCancelRequest;
import com.study.payment.dto.payment.PaymentCreateRequest;
import com.study.payment.external.portone.PortOneClient;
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
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@Transactional
class PaymentControllerTest {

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

    private String jwtToken;
    private Long userId;
    private Product testProduct;

    @BeforeEach
    void setUp() throws Exception {
        mockMvc = MockMvcBuilders
            .webAppContextSetup(webApplicationContext)
            .apply(springSecurity())
            .build();

        paymentRepository.deleteAll();
        productRepository.deleteAll();
        userRepository.deleteAll();

        RegisterRequest registerRequest = new RegisterRequest("paymentuser", "password123");
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registerRequest)))
            .andExpect(status().isOk())
            .andReturn();

        String response = result.getResponse().getContentAsString();
        jwtToken = objectMapper.readTree(response).get("token").asText();

        User user = userRepository.findByUsername("paymentuser").orElseThrow();
        userId = user.getId();

        testProduct = productRepository.save(
            Product.create("Test Product", new BigDecimal("50000"), "Test Description", 10)
        );
    }

    @Test
    @DisplayName("유효한 상품으로 결제 생성 엔드포인트는 성공해야 함")
    void testCreatePaymentWithValidProduct() throws Exception {
        PaymentCreateRequest request = new PaymentCreateRequest(testProduct.getId());

        mockMvc.perform(post("/api/v1/payments")
                .header("Authorization", "Bearer " + jwtToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.userId").value(userId))
            .andExpect(jsonPath("$.productId").value(testProduct.getId()))
            .andExpect(jsonPath("$.productName").value("Test Product"))
            .andExpect(jsonPath("$.amount").value(50000))
            .andExpect(jsonPath("$.status").value("PENDING"));

        assertThat(paymentRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("존재하지 않는 상품으로 결제 생성은 실패해야 함")
    void testCreatePaymentFailsForNonExistentProduct() throws Exception {
        PaymentCreateRequest request = new PaymentCreateRequest(99999L);

        mockMvc.perform(post("/api/v1/payments")
                .header("Authorization", "Bearer " + jwtToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @DisplayName("ID로 결제 조회는 올바른 데이터를 반환해야 함")
    void testGetPaymentByIdReturnsCorrectData() throws Exception {
        Payment payment = Payment.create(userId, testProduct.getId(), testProduct.getPrice());
        Payment savedPayment = paymentRepository.save(payment);

        mockMvc.perform(get("/api/v1/payments/" + savedPayment.getId())
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(savedPayment.getId()))
            .andExpect(jsonPath("$.userId").value(userId))
            .andExpect(jsonPath("$.productId").value(testProduct.getId()))
            .andExpect(jsonPath("$.productName").value("Test Product"))
            .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    @DisplayName("사용자 결제 조회는 필터링된 목록을 반환해야 함")
    void testGetUserPaymentsReturnsFilteredList() throws Exception {
        Payment payment1 = Payment.create(userId, testProduct.getId(), testProduct.getPrice());
        Payment payment2 = Payment.create(userId, testProduct.getId(), testProduct.getPrice());
        paymentRepository.save(payment1);
        paymentRepository.save(payment2);

        mockMvc.perform(get("/api/v1/payments")
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].userId").value(userId))
            .andExpect(jsonPath("$[1].userId").value(userId));
    }

    @Test
    @DisplayName("PENDING 결제에 대한 결제 취소는 성공해야 함")
    void testCancelPaymentSucceedsForPendingPayment() throws Exception {
        Payment payment = Payment.create(userId, testProduct.getId(), testProduct.getPrice());
        Payment savedPayment = paymentRepository.save(payment);

        PaymentCancelRequest cancelRequest = new PaymentCancelRequest("User requested cancellation");

        mockMvc.perform(post("/api/v1/payments/" + savedPayment.getId() + "/cancel")
                .header("Authorization", "Bearer " + jwtToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(cancelRequest)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(savedPayment.getId()))
            .andExpect(jsonPath("$.status").value("CANCELLED"));

        Payment cancelledPayment = paymentRepository.findById(savedPayment.getId()).orElseThrow();
        assertThat(cancelledPayment.getStatus()).isEqualTo(PaymentStatus.CANCELLED);
    }

    @Test
    @DisplayName("APPROVED 결제에 대한 결제 취소는 실패해야 함")
    void testCancelPaymentFailsForApprovedPayment() throws Exception {
        Payment payment = Payment.create(userId, testProduct.getId(), testProduct.getPrice());
        Payment processedPayment = payment.process("portone-test-id");
        Payment approvedPayment = processedPayment.approve();
        Payment savedPayment = paymentRepository.save(approvedPayment);

        PaymentCancelRequest cancelRequest = new PaymentCancelRequest("User requested cancellation");

        mockMvc.perform(post("/api/v1/payments/" + savedPayment.getId() + "/cancel")
                .header("Authorization", "Bearer " + jwtToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(cancelRequest)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }
}
