package com.study.payment.integration;

import com.study.payment.domain.Payment;
import com.study.payment.domain.Product;
import com.study.payment.domain.Role;
import com.study.payment.domain.User;
import com.study.payment.dto.payment.PaymentCancelRequest;
import com.study.payment.dto.product.ProductCreateRequest;
import com.study.payment.external.portone.PortOneClient;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@Transactional
class SecurityEdgeCaseTest {

    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private PaymentRepository paymentRepository;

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
    @DisplayName("Security: Product creation requires authentication")
    void testProductCreationRequiresAuthentication() throws Exception {
        ProductCreateRequest request = new ProductCreateRequest(
            "Unauthorized Product",
            new BigDecimal("10000"),
            "Test Description",
            100
        );

        // Attempt to create product without authentication
        mockMvc.perform(post("/api/v1/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Security: User cannot cancel another user's payment")
    void testUserCannotCancelAnotherUsersPayment() throws Exception {
        // Create two users
        User user1 = User.create("user1", passwordEncoder.encode("password123"), Role.USER);
        User user2 = User.create("user2", passwordEncoder.encode("password123"), Role.USER);
        User savedUser1 = userRepository.save(user1);
        User savedUser2 = userRepository.save(user2);

        // Create a product
        Product product = productRepository.save(
            Product.create("Shared Product", new BigDecimal("20000"), "Test Product", 10)
        );

        // Create a payment for user1
        Payment payment = Payment.create(savedUser1.getId(), product.getId(), product.getPrice());
        Payment savedPayment = paymentRepository.save(payment);

        // Generate token for user2
        String user2Token = jwtTokenProvider.generateToken(savedUser2);

        // User2 attempts to cancel user1's payment - should fail
        PaymentCancelRequest cancelRequest = new PaymentCancelRequest("Unauthorized cancellation attempt");
        mockMvc.perform(post("/api/v1/payments/" + savedPayment.getId() + "/cancel")
                .header("Authorization", "Bearer " + user2Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(cancelRequest)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("PAYMENT_OWNERSHIP_ERROR"));
    }

    @Test
    @DisplayName("Security: Payment creation endpoint requires valid JWT")
    void testPaymentCreationRequiresValidJwt() throws Exception {
        // Create a product first
        Product product = productRepository.save(
            Product.create("Test Product", new BigDecimal("15000"), "Description", 5)
        );

        String requestBody = """
            {
                "productId": %d
            }
            """.formatted(product.getId());

        // Attempt to create payment without token
        mockMvc.perform(post("/api/v1/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Security: Confirm payment endpoint requires authentication")
    void testConfirmPaymentRequiresAuthentication() throws Exception {
        // Attempt to confirm a payment without authentication
        mockMvc.perform(post("/api/v1/payments/1/confirm"))
            .andExpect(status().isUnauthorized());
    }
}
