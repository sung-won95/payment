package com.study.payment.frontend;

import com.study.payment.domain.Product;
import com.study.payment.external.portone.PortOneClient;
import com.study.payment.repository.PaymentRepository;
import com.study.payment.repository.ProductRepository;
import com.study.payment.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@Transactional
class PaymentPageTest {

    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private UserRepository userRepository;

    @MockitoBean
    private PortOneClient portOneClient;

    private Product testProduct;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
            .webAppContextSetup(webApplicationContext)
            .build();

        paymentRepository.deleteAll();
        productRepository.deleteAll();
        userRepository.deleteAll();

        testProduct = productRepository.save(
            Product.create("Test Product", new BigDecimal("50000"), "Test Description", 10)
        );
    }

    @Test
    @DisplayName("Payment page loads with product information placeholders")
    void testPaymentPageLoadsWithProductInformation() throws Exception {
        mockMvc.perform(get("/payment.html")
                .param("productId", testProduct.getId().toString()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("id=\"product-name\"")))
            .andExpect(content().string(containsString("id=\"product-price\"")))
            .andExpect(content().string(containsString("id=\"pay-button\"")));
    }

    @Test
    @DisplayName("PortOne SDK script is included in payment page")
    void testPortOneSdkInitializesCorrectly() throws Exception {
        mockMvc.perform(get("/payment.html"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("https://cdn.portone.io/v2/browser-sdk.js")));
    }

    @Test
    @DisplayName("Payment result section exists for success/failure display")
    void testPaymentResultDisplaysSuccessFailureMessage() throws Exception {
        mockMvc.perform(get("/payment.html"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("id=\"payment-result\"")))
            .andExpect(content().string(containsString("id=\"result-message\"")));
    }
}
