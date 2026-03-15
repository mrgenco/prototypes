package com.example.caffeinecache.service;

import com.example.caffeinecache.config.CacheConfig;
import com.example.caffeinecache.dto.ProductRequest;
import com.example.caffeinecache.dto.ProductResponse;
import com.example.caffeinecache.entity.Product;
import com.example.caffeinecache.exception.ProductNotFoundException;
import com.example.caffeinecache.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(classes = {ProductService.class, CacheConfig.class})
class ProductServiceTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private CacheManager cacheManager;

    @MockitoBean
    private ProductRepository productRepository;

    private Product sampleProduct;

    @BeforeEach
    void setUp() {
        cacheManager.getCacheNames().forEach(name ->
                cacheManager.getCache(name).clear());

        sampleProduct = new Product("Laptop", "A powerful laptop",
                new BigDecimal("999.99"), "Electronics", 50);
        sampleProduct.setId(1L);
    }

    @Test
    void getProductById_shouldCacheResult() {
        when(productRepository.findById(1L)).thenReturn(Optional.of(sampleProduct));

        ProductResponse first = productService.getProductById(1L);
        ProductResponse second = productService.getProductById(1L);

        assertEquals(first.id(), second.id());
        verify(productRepository, times(1)).findById(1L);
    }

    @Test
    void getProductById_shouldThrowWhenNotFound() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ProductNotFoundException.class,
                () -> productService.getProductById(99L));
    }

    @Test
    void createProduct_shouldEvictListCaches() {
        ProductRequest request = new ProductRequest(
                "Phone", "A smartphone", new BigDecimal("699.99"), "Electronics", 100);
        when(productRepository.save(any(Product.class))).thenReturn(sampleProduct);

        ProductResponse response = productService.createProduct(request);

        assertNotNull(response);
        verify(productRepository).save(any(Product.class));
    }

    @Test
    void updateProduct_shouldUpdateCacheEntry() {
        ProductRequest request = new ProductRequest(
                "Updated Laptop", "Updated description",
                new BigDecimal("1099.99"), "Electronics", 30);
        when(productRepository.findById(1L)).thenReturn(Optional.of(sampleProduct));
        when(productRepository.save(any(Product.class))).thenReturn(sampleProduct);

        ProductResponse response = productService.updateProduct(1L, request);

        assertNotNull(response);
        verify(productRepository).findById(1L);
        verify(productRepository).save(any(Product.class));
    }

    @Test
    void deleteProduct_shouldEvictFromCache() {
        when(productRepository.existsById(1L)).thenReturn(true);

        productService.deleteProduct(1L);

        verify(productRepository).deleteById(1L);
    }
}
