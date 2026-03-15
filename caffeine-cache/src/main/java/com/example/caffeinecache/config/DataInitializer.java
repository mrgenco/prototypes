package com.example.caffeinecache.config;

import com.example.caffeinecache.entity.Product;
import com.example.caffeinecache.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.util.List;

@Configuration
public class DataInitializer {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    @Bean
    CommandLineRunner seedProducts(ProductRepository repository) {
        return args -> {
            if (repository.count() > 0) {
                log.info("Products already seeded, skipping.");
                return;
            }

            List<Product> products = List.of(
                    new Product("MacBook Pro 16\"", "Apple M3 Max chip, 36GB RAM", new BigDecimal("3499.99"), "Electronics", 25),
                    new Product("Dell XPS 15", "Intel i9, 32GB RAM, 1TB SSD", new BigDecimal("2199.99"), "Electronics", 40),
                    new Product("Sony WH-1000XM5", "Wireless noise-cancelling headphones", new BigDecimal("349.99"), "Electronics", 150),
                    new Product("Samsung 4K Monitor", "32\" UHD IPS display", new BigDecimal("449.99"), "Electronics", 60),
                    new Product("Ergonomic Office Chair", "Lumbar support, adjustable armrests", new BigDecimal("599.99"), "Furniture", 30),
                    new Product("Standing Desk", "Electric height-adjustable, 60\"", new BigDecimal("749.99"), "Furniture", 20),
                    new Product("Bookshelf", "5-tier solid wood shelf", new BigDecimal("189.99"), "Furniture", 45),
                    new Product("Running Shoes", "Lightweight mesh, cushioned sole", new BigDecimal("129.99"), "Sports", 200),
                    new Product("Yoga Mat", "Non-slip, 6mm thick", new BigDecimal("39.99"), "Sports", 300),
                    new Product("Dumbbell Set", "Adjustable 5-50 lbs pair", new BigDecimal("299.99"), "Sports", 80),
                    new Product("Java Concurrency in Practice", "By Brian Goetz", new BigDecimal("49.99"), "Books", 100),
                    new Product("Clean Code", "By Robert C. Martin", new BigDecimal("39.99"), "Books", 120)
            );

            repository.saveAll(products);
            log.info("Seeded {} products into the database.", products.size());
        };
    }
}
