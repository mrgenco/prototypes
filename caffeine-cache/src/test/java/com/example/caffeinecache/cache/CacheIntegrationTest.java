package com.example.caffeinecache.cache;

import com.example.caffeinecache.dto.ProductRequest;
import com.example.caffeinecache.dto.ProductResponse;
import com.example.caffeinecache.repository.ProductRepository;
import com.example.caffeinecache.service.ProductService;
import com.github.benmanes.caffeine.cache.stats.CacheStats;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.interceptor.SimpleKey;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for the Caffeine cache layer.
 *
 * Uses a real H2 database (no repository mocks) and verifies cache behavior
 * via Caffeine's native stats API (hit/miss counts) and direct cache inspection.
 */
@SpringBootTest
class CacheIntegrationTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CacheManager cacheManager;

    private static final ProductRequest LAPTOP = new ProductRequest(
            "Laptop", "A powerful laptop", BigDecimal.valueOf(999.99), "Electronics", 50);

    private static final ProductRequest PHONE = new ProductRequest(
            "Phone", "A smartphone", BigDecimal.valueOf(699.99), "Electronics", 100);

    private static final ProductRequest CHAIR = new ProductRequest(
            "Chair", "An ergonomic chair", BigDecimal.valueOf(299.99), "Furniture", 20);

    @BeforeEach
    void setUp() {
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
        productRepository.deleteAll();
    }

    // --- products cache (@Cacheable / @CachePut / @CacheEvict by key) ---

    @Test
    void getProductById_firstCallMissesCache_secondCallHitsCache() {
        ProductResponse created = productService.createProduct(LAPTOP);

        CacheStats before = stats("products");
        productService.getProductById(created.id()); // miss
        productService.getProductById(created.id()); // hit

        CacheStats after = stats("products");
        assertThat(after.missCount() - before.missCount()).isEqualTo(1);
        assertThat(after.hitCount() - before.hitCount()).isEqualTo(1);
    }

    @Test
    void getProductById_cachedValueMatchesDatabaseValue() {
        ProductResponse created = productService.createProduct(LAPTOP);

        ProductResponse first = productService.getProductById(created.id());
        ProductResponse second = productService.getProductById(created.id());

        assertThat(second).isEqualTo(first);
        assertThat(second.name()).isEqualTo("Laptop");
        assertThat(second.price()).isEqualByComparingTo(BigDecimal.valueOf(999.99));
    }

    @Test
    void getProductById_differentIdsCachedIndependently() {
        ProductResponse laptop = productService.createProduct(LAPTOP);
        ProductResponse phone = productService.createProduct(PHONE);

        CacheStats before = stats("products");
        productService.getProductById(laptop.id()); // miss
        productService.getProductById(phone.id());  // miss (different key)
        productService.getProductById(laptop.id()); // hit
        productService.getProductById(phone.id());  // hit

        CacheStats after = stats("products");
        assertThat(after.missCount() - before.missCount()).isEqualTo(2);
        assertThat(after.hitCount() - before.hitCount()).isEqualTo(2);
    }

    @Test
    void updateProduct_updatesProductsCacheEntry() {
        ProductResponse created = productService.createProduct(LAPTOP);
        // Warm up the cache
        productService.getProductById(created.id());

        ProductRequest updated = new ProductRequest(
                "Laptop Pro", "Upgraded laptop", BigDecimal.valueOf(1299.99), "Electronics", 30);
        productService.updateProduct(created.id(), updated);

        // Should return updated value from cache (no DB round-trip needed)
        CacheStats before = stats("products");
        ProductResponse fromCache = productService.getProductById(created.id());
        CacheStats after = stats("products");

        assertThat(fromCache.name()).isEqualTo("Laptop Pro");
        assertThat(fromCache.price()).isEqualByComparingTo(BigDecimal.valueOf(1299.99));
        assertThat(after.hitCount() - before.hitCount()).isEqualTo(1);
    }

    @Test
    void deleteProduct_evictsProductFromProductsCache() {
        ProductResponse created = productService.createProduct(LAPTOP);
        productService.getProductById(created.id()); // populate cache

        assertThat(cacheEntry("products", created.id())).isNotNull();

        productService.deleteProduct(created.id());

        assertThat(cacheEntry("products", created.id())).isNull();
    }

    // --- allProducts cache (@Cacheable / @CacheEvict allEntries) ---

    @Test
    void getAllProducts_firstCallMissesCache_secondCallHitsCache() {
        productService.createProduct(LAPTOP);
        productService.createProduct(PHONE);

        CacheStats before = stats("allProducts");
        productService.getAllProducts(); // miss
        productService.getAllProducts(); // hit

        CacheStats after = stats("allProducts");
        assertThat(after.missCount() - before.missCount()).isEqualTo(1);
        assertThat(after.hitCount() - before.hitCount()).isEqualTo(1);
    }

    @Test
    void createProduct_evictsAllProductsCache() {
        productService.createProduct(LAPTOP);
        productService.getAllProducts(); // populate cache

        assertThat(cacheEntry("allProducts", SimpleKey.EMPTY)).isNotNull();

        productService.createProduct(PHONE); // should evict allProducts

        assertThat(cacheEntry("allProducts", SimpleKey.EMPTY)).isNull();
    }

    @Test
    void createProduct_allProductsCacheReflectsNewProductAfterEviction() {
        productService.createProduct(LAPTOP);
        List<ProductResponse> before = productService.getAllProducts(); // caches 1 product

        productService.createProduct(PHONE); // evicts cache

        List<ProductResponse> after = productService.getAllProducts(); // re-queries DB
        assertThat(after).hasSize(before.size() + 1);
    }

    @Test
    void updateProduct_evictsAllProductsCache() {
        ProductResponse created = productService.createProduct(LAPTOP);
        productService.getAllProducts(); // populate cache

        ProductRequest updated = new ProductRequest(
                "Laptop Pro", "Upgraded", BigDecimal.valueOf(1299.99), "Electronics", 30);
        productService.updateProduct(created.id(), updated); // should evict allProducts

        assertThat(cacheEntry("allProducts", SimpleKey.EMPTY)).isNull();
    }

    @Test
    void deleteProduct_evictsAllProductsCache() {
        ProductResponse created = productService.createProduct(LAPTOP);
        productService.getAllProducts(); // populate cache

        productService.deleteProduct(created.id());

        assertThat(cacheEntry("allProducts", SimpleKey.EMPTY)).isNull();
    }

    // --- productsByCategory cache (@Cacheable / @CacheEvict allEntries) ---

    @Test
    void getProductsByCategory_firstCallMissesCache_secondCallHitsCache() {
        productService.createProduct(LAPTOP);
        productService.createProduct(PHONE);

        CacheStats before = stats("productsByCategory");
        productService.getProductsByCategory("Electronics"); // miss
        productService.getProductsByCategory("Electronics"); // hit

        CacheStats after = stats("productsByCategory");
        assertThat(after.missCount() - before.missCount()).isEqualTo(1);
        assertThat(after.hitCount() - before.hitCount()).isEqualTo(1);
    }

    @Test
    void getProductsByCategory_differentCategoriesCachedIndependently() {
        productService.createProduct(LAPTOP);
        productService.createProduct(CHAIR);

        CacheStats before = stats("productsByCategory");
        productService.getProductsByCategory("Electronics"); // miss
        productService.getProductsByCategory("Furniture");   // miss (different key)
        productService.getProductsByCategory("Electronics"); // hit
        productService.getProductsByCategory("Furniture");   // hit

        CacheStats after = stats("productsByCategory");
        assertThat(after.missCount() - before.missCount()).isEqualTo(2);
        assertThat(after.hitCount() - before.hitCount()).isEqualTo(2);
    }

    @Test
    void createProduct_evictsProductsByCategoryCache() {
        productService.createProduct(LAPTOP);
        productService.getProductsByCategory("Electronics"); // populate cache

        assertThat(cacheEntry("productsByCategory", "Electronics")).isNotNull();

        productService.createProduct(PHONE); // should evict productsByCategory (allEntries)

        assertThat(cacheEntry("productsByCategory", "Electronics")).isNull();
    }

    @Test
    void createProduct_productsByCategoryCacheReflectsNewProductAfterEviction() {
        productService.createProduct(LAPTOP);
        List<ProductResponse> before = productService.getProductsByCategory("Electronics");

        productService.createProduct(PHONE); // evicts cache

        List<ProductResponse> after = productService.getProductsByCategory("Electronics");
        assertThat(after).hasSize(before.size() + 1);
    }

    @Test
    void deleteProduct_evictsProductsByCategoryCache() {
        ProductResponse created = productService.createProduct(LAPTOP);
        productService.getProductsByCategory("Electronics"); // populate cache

        productService.deleteProduct(created.id());

        assertThat(cacheEntry("productsByCategory", "Electronics")).isNull();
    }

    // --- Cross-cache consistency ---

    @Test
    void updateProduct_updatesProductsCacheAndEvictsListCaches() {
        ProductResponse created = productService.createProduct(LAPTOP);
        // Warm up all caches
        productService.getProductById(created.id());
        productService.getAllProducts();
        productService.getProductsByCategory("Electronics");

        ProductRequest updated = new ProductRequest(
                "Laptop Pro", "Upgraded", BigDecimal.valueOf(1299.99), "Electronics", 30);
        productService.updateProduct(created.id(), updated);

        // products cache: updated in-place — should be a cache hit with new value
        CacheStats before = stats("products");
        ProductResponse fromCache = productService.getProductById(created.id());
        assertThat(stats("products").hitCount() - before.hitCount()).isEqualTo(1);
        assertThat(fromCache.name()).isEqualTo("Laptop Pro");

        // list caches: evicted — next calls go to DB
        assertThat(cacheEntry("allProducts", SimpleKey.EMPTY)).isNull();
        assertThat(cacheEntry("productsByCategory", "Electronics")).isNull();
    }

    @Test
    void deleteProduct_evictsAllRelatedCacheEntries() {
        ProductResponse created = productService.createProduct(LAPTOP);
        // Warm up all caches
        productService.getProductById(created.id());
        productService.getAllProducts();
        productService.getProductsByCategory("Electronics");

        productService.deleteProduct(created.id());

        assertThat(cacheEntry("products", created.id())).isNull();
        assertThat(cacheEntry("allProducts", SimpleKey.EMPTY)).isNull();
        assertThat(cacheEntry("productsByCategory", "Electronics")).isNull();
    }

    // --- Helpers ---

    private CacheStats stats(String cacheName) {
        CaffeineCache cache = (CaffeineCache) cacheManager.getCache(cacheName);
        return cache.getNativeCache().stats();
    }

    private Object cacheEntry(String cacheName, Object key) {
        org.springframework.cache.Cache.ValueWrapper wrapper =
                cacheManager.getCache(cacheName).get(key);
        return wrapper != null ? wrapper.get() : null;
    }
}
