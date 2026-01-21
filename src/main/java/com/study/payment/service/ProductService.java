package com.study.payment.service;

import com.study.payment.domain.Product;
import com.study.payment.dto.product.ProductCreateRequest;
import com.study.payment.dto.product.ProductResponse;
import com.study.payment.dto.product.ProductUpdateRequest;
import com.study.payment.exception.ProductNotFoundException;
import com.study.payment.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Transactional
    public ProductResponse createProduct(ProductCreateRequest request) {
        Product product = Product.create(
                request.name(),
                request.price(),
                request.description(),
                request.stock()
        );
        
        Product savedProduct = productRepository.save(product);
        return ProductResponse.from(savedProduct);
    }

    public ProductResponse getProduct(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        
        return ProductResponse.from(product);
    }

    public List<ProductResponse> getAllProducts() {
        return productRepository.findAll().stream()
                .map(ProductResponse::from)
                .collect(Collectors.toList());
    }

    @Transactional
    public ProductResponse updateProduct(Long id, ProductUpdateRequest request) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        
        // 새 값으로 업데이트된 상품 생성 또는 기존 값 유지
        Product updatedProduct = Product.create(
                request.name() != null ? request.name() : product.getName(),
                request.price() != null ? request.price() : product.getPrice(),
                request.description() != null ? request.description() : product.getDescription(),
                request.stock() != null ? request.stock() : product.getStock()
        );
        
        // ID 보존
        Product saved = productRepository.save(updatedProduct);
        return ProductResponse.from(saved);
    }

    @Transactional
    public void deleteProduct(Long id) {
        if (!productRepository.existsById(id)) {
            throw new ProductNotFoundException(id);
        }
        
        productRepository.deleteById(id);
    }
}
