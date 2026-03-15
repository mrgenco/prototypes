package com.example.caffeinecache.controller;

import com.example.caffeinecache.service.ProductService;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/cache")
public class CacheController {

    private final CacheManager cacheManager;
    private final ProductService productService;

    public CacheController(CacheManager cacheManager, ProductService productService) {
        this.cacheManager = cacheManager;
        this.productService = productService;
    }

    @GetMapping("/statistics")
    public ResponseEntity<Map<String, Object>> getAllCacheStatistics() {
        Map<String, Object> allStats = new LinkedHashMap<>();
        for (String cacheName : cacheManager.getCacheNames()) {
            allStats.put(cacheName, getCacheStats(cacheName));
        }
        return ResponseEntity.ok(allStats);
    }

    @GetMapping("/statistics/{cacheName}")
    public ResponseEntity<Map<String, Object>> getCacheStatistics(@PathVariable String cacheName) {
        var cache = cacheManager.getCache(cacheName);
        if (cache == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(getCacheStats(cacheName));
    }

    @GetMapping("/{cacheName}")
    public ResponseEntity<Map<String, Object>> getCacheEntries(@PathVariable String cacheName) {
        var cache = cacheManager.getCache(cacheName);
        if (cache == null) {
            return ResponseEntity.notFound().build();
        }
        var caffeineCache = ((CaffeineCache) cache).getNativeCache();
        Map<String, Object> entries = new LinkedHashMap<>();
        caffeineCache.asMap().forEach((key, value) -> entries.put(String.valueOf(key), value));
        return ResponseEntity.ok(entries);
    }

    @DeleteMapping("/{cacheName}")
    public ResponseEntity<Map<String, String>> clearCache(@PathVariable String cacheName) {
        var cache = cacheManager.getCache(cacheName);
        if (cache == null) {
            return ResponseEntity.notFound().build();
        }
        cache.clear();
        return ResponseEntity.ok(Map.of("message", "Cache '" + cacheName + "' cleared"));
    }

    @DeleteMapping
    public ResponseEntity<Map<String, String>> clearAllCaches() {
        cacheManager.getCacheNames().forEach(name -> {
            var cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.clear();
            }
        });
        return ResponseEntity.ok(Map.of("message", "All caches cleared"));
    }

    @PostMapping("/refresh")
    public ResponseEntity<Map<String, String>> refreshCaches() {
        cacheManager.getCacheNames().forEach(name -> {
            var cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.clear();
            }
        });
        productService.getAllProducts();
        return ResponseEntity.ok(Map.of("message", "All caches cleared and re-populated"));
    }

    private Map<String, Object> getCacheStats(String cacheName) {
        var cache = (CaffeineCache) cacheManager.getCache(cacheName);
        var nativeCache = cache.getNativeCache();
        var stats = nativeCache.stats();

        Map<String, Object> statsMap = new LinkedHashMap<>();
        statsMap.put("size", nativeCache.estimatedSize());
        statsMap.put("hitCount", stats.hitCount());
        statsMap.put("missCount", stats.missCount());
        statsMap.put("hitRate", stats.hitRate());
        statsMap.put("missRate", stats.missRate());
        statsMap.put("evictionCount", stats.evictionCount());
        statsMap.put("loadCount", stats.loadCount());
        return statsMap;
    }
}
