package com.study.payment.controller;

import com.study.payment.domain.Product;
import com.study.payment.dto.auth.RegisterRequest;
import com.study.payment.dto.product.ProductCreateRequest;
import com.study.payment.dto.product.ProductUpdateRequest;
import com.study.payment.repository.ProductRepository;
import com.study.payment.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@Transactional
class ProductControllerTest {

    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserRepository userRepository;

    private String jwtToken;

    @BeforeEach
    void setUp() throws Exception {
        mockMvc = MockMvcBuilders
            .webAppContextSetup(webApplicationContext)
            .apply(springSecurity())
            .build();
        
        productRepository.deleteAll();
        userRepository.deleteAll();

        // 사용자 등록 및 JWT 토큰 획듍
        RegisterRequest registerRequest = new RegisterRequest("testuser", "password123");
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registerRequest)))
            .andExpect(status().isOk())
            .andReturn();

        String response = result.getResponse().getContentAsString();
        jwtToken = objectMapper.readTree(response).get("token").asText();
    }

    @Test
    @DisplayName("API를 통한 상품 생성은 유효한 데이터로 성공해야 함")
    void testProductCreationViaApi() throws Exception {
        // given
        ProductCreateRequest request = new ProductCreateRequest(
            "Test Product",
            new BigDecimal("10000"),
            "Test Description",
            100
        );

        // when & then
        mockMvc.perform(post("/api/v1/products")
                .header("Authorization", "Bearer " + jwtToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("Test Product"))
            .andExpect(jsonPath("$.price").value(10000))
            .andExpect(jsonPath("$.description").value("Test Description"))
            .andExpect(jsonPath("$.stock").value(100));

        assertThat(productRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("상품 조회는 올바른 데이터를 반환해야 함")
    void testProductRetrieval() throws Exception {
        // given
        Product product = Product.create(
            "Existing Product",
            new BigDecimal("20000"),
            "Existing Description",
            50
        );
        Product saved = productRepository.save(product);

        // when & then
        mockMvc.perform(get("/api/v1/products/" + saved.getId())
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(saved.getId()))
            .andExpect(jsonPath("$.name").value("Existing Product"))
            .andExpect(jsonPath("$.price").value(20000))
            .andExpect(jsonPath("$.stock").value(50));
    }

    @Test
    @DisplayName("재고 검증은 음수 값을 방지해야 함")
    void testStockValidationPreventsNegativeValues() throws Exception {
        // given
        ProductCreateRequest request = new ProductCreateRequest(
            "Invalid Product",
            new BigDecimal("10000"),
            "Test Description",
            -10
        );

        // when & then
        mockMvc.perform(post("/api/v1/products")
                .header("Authorization", "Bearer " + jwtToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("모든 상품 조회는 상품 목록을 반환해야 함")
    void testGetAllProducts() throws Exception {
        // given
        productRepository.save(Product.create("Product 1", new BigDecimal("10000"), "Desc 1", 10));
        productRepository.save(Product.create("Product 2", new BigDecimal("20000"), "Desc 2", 20));

        // when & then
        mockMvc.perform(get("/api/v1/products")
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    @DisplayName("상품 업데이트는 상품 데이터를 수정해야 함")
    void testUpdateProduct() throws Exception {
        // given
        Product product = productRepository.save(
            Product.create("Original Product", new BigDecimal("10000"), "Original Desc", 100)
        );

        ProductUpdateRequest updateRequest = new ProductUpdateRequest(
            "Updated Product",
            new BigDecimal("15000"),
            "Updated Desc",
            50
        );

        // when & then
        mockMvc.perform(put("/api/v1/products/" + product.getId())
                .header("Authorization", "Bearer " + jwtToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updateRequest)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Updated Product"))
            .andExpect(jsonPath("$.price").value(15000))
            .andExpect(jsonPath("$.stock").value(50));
    }

    @Test
    @DisplayName("상품 삭제는 데이터베이스에서 상품을 제거해야 함")
    void testDeleteProduct() throws Exception {
        // given
        Product product = productRepository.save(
            Product.create("Product to Delete", new BigDecimal("10000"), "Desc", 100)
        );

        // when & then
        mockMvc.perform(delete("/api/v1/products/" + product.getId())
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isNoContent());

        assertThat(productRepository.findById(product.getId())).isEmpty();
    }

    @Test
    @DisplayName("존재하지 않는 상품 조회는 404를 반환해야 함")
    void testGetNonExistentProduct() throws Exception {
        // when & then
        mockMvc.perform(get("/api/v1/products/99999")
                .header("Authorization", "Bearer " + jwtToken))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }
}
