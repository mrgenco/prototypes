package com.example.caffeinecache.service;

import com.example.caffeinecache.dto.ProductRequest;
import com.example.caffeinecache.dto.ProductResponse;
import com.example.caffeinecache.entity.Product;
import com.example.caffeinecache.exception.ProductNotFoundException;
import com.example.caffeinecache.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);

    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Cacheable(value = "products", key = "#id")
    public ProductResponse getProductById(Long id) {
        log.debug("Fetching product from database with id: {}", id);
        return productRepository.findById(id)
                .map(ProductResponse::from)
                .orElseThrow(() -> new ProductNotFoundException(id));
    }

    @Cacheable(value = "productsByCategory", key = "#category")
    public List<ProductResponse> getProductsByCategory(String category) {
        log.debug("Fetching products from database for category: {}", category);
        return productRepository.findByCategory(category).stream()
                .map(ProductResponse::from)
                .toList();
    }

    @Cacheable(value = "allProducts")
    public List<ProductResponse> getAllProducts() {
        log.debug("Fetching all products from database");
        return productRepository.findAll().stream()
                .map(ProductResponse::from)
                .toList();
    }

    public List<ProductResponse> getAllProductsDB() {
        log.debug("Fetching all products from database");
        return productRepository.findAll().stream()
                .map(ProductResponse::from)
                .toList();
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "allProducts", allEntries = true),
            @CacheEvict(value = "productsByCategory", allEntries = true)
    })
    public ProductResponse createProduct(ProductRequest request) {
        Product product = new Product(
                request.name(),
                request.description(),
                request.price(),
                request.category(),
                request.stockQuantity()
        );
        Product saved = productRepository.save(product);
        log.debug("Created product with id: {}", saved.getId());
        return ProductResponse.from(saved);
    }

    @Transactional
    @Caching(
            put = @CachePut(value = "products", key = "#id"),
            evict = {
                    @CacheEvict(value = "allProducts", allEntries = true),
                    @CacheEvict(value = "productsByCategory", allEntries = true)
            }
    )
    public ProductResponse updateProduct(Long id, ProductRequest request) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        product.setName(request.name());
        product.setDescription(request.description());
        product.setPrice(request.price());
        product.setCategory(request.category());
        product.setStockQuantity(request.stockQuantity());
        Product updated = productRepository.save(product);
        log.debug("Updated product with id: {}", updated.getId());
        return ProductResponse.from(updated);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "products", key = "#id"),
            @CacheEvict(value = "allProducts", allEntries = true),
            @CacheEvict(value = "productsByCategory", allEntries = true)
    })
    public void deleteProduct(Long id) {
        if (!productRepository.existsById(id)) {
            throw new ProductNotFoundException(id);
        }
        productRepository.deleteById(id);
        log.debug("Deleted product with id: {}", id);
    }
}
