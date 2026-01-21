package com.study.payment.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.*;

class ProductTest {

    @Test
    @DisplayName("Product.create()는 유효한 파라미터로 상품을 생성해야 함")
    void testProductCreate() {
        // given
        String name = "Test Product";
        BigDecimal price = new BigDecimal("10000");
        String description = "Test Description";
        Integer stock = 100;

        // when
        Product product = Product.create(name, price, description, stock);

        // then
        assertThat(product).isNotNull();
        assertThat(product.getName()).isEqualTo(name);
        assertThat(product.getPrice()).isEqualByComparingTo(price);
        assertThat(product.getDescription()).isEqualTo(description);
        assertThat(product.getStock()).isEqualTo(stock);
    }

    @Test
    @DisplayName("Product.create()는 가격이 0이거나 음수일 때 예외를 발생시켜야 함")
    void testProductCreateWithInvalidPrice() {
        // given
        String name = "Test Product";
        BigDecimal zeroPrice = BigDecimal.ZERO;
        BigDecimal negativePrice = new BigDecimal("-100");
        String description = "Test Description";
        Integer stock = 100;

        // when & then
        assertThatThrownBy(() -> Product.create(name, zeroPrice, description, stock))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("가격은 0보다 커야 합니다");

        assertThatThrownBy(() -> Product.create(name, negativePrice, description, stock))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("가격은 0보다 커야 합니다");
    }

    @Test
    @DisplayName("Product.create()는 재고가 음수일 때 예외를 발생시켜야 함")
    void testProductCreateWithNegativeStock() {
        // given
        String name = "Test Product";
        BigDecimal price = new BigDecimal("10000");
        String description = "Test Description";
        Integer negativeStock = -10;

        // when & then
        assertThatThrownBy(() -> Product.create(name, price, description, negativeStock))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("재고는 0 이상이어야 합니다");
    }

    @Test
    @DisplayName("decreaseStock()은 재고를 올바르게 감소시켜야 함")
    void testDecreaseStock() {
        // given
        Product product = Product.create("Test Product", new BigDecimal("10000"), "Description", 100);

        // when
        Product updatedProduct = product.decreaseStock(30);

        // then
        assertThat(updatedProduct.getStock()).isEqualTo(70);
        assertThat(product.getStock()).isEqualTo(100); // 원본은 변경되지 않아야 함
    }

    @Test
    @DisplayName("decreaseStock()은 재고 부족 시 예외를 발생시켜야 함")
    void testDecreaseStockWithInsufficientStock() {
        // given
        Product product = Product.create("Test Product", new BigDecimal("10000"), "Description", 10);

        // when & then
        assertThatThrownBy(() -> product.decreaseStock(20))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("재고 부족");
    }

    @Test
    @DisplayName("decreaseStock()은 수량이 0이거나 음수일 때 예외를 발생시켜야 함")
    void testDecreaseStockWithInvalidQuantity() {
        // given
        Product product = Product.create("Test Product", new BigDecimal("10000"), "Description", 100);

        // when & then
        assertThatThrownBy(() -> product.decreaseStock(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("수량은 양수여야 합니다");

        assertThatThrownBy(() -> product.decreaseStock(-5))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("수량은 양수여야 합니다");
    }
}
