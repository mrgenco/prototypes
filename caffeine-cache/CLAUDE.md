# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Spring Boot 3.4.3 application demonstrating Caffeine caching with a product CRUD REST API. Java 21, Maven build, PostgreSQL for production, H2 for tests.

## Common Commands

```bash
# Start PostgreSQL (required for local dev)
docker-compose up -d

# Build
mvn clean install

# Run application (localhost:8080)
mvn spring-boot:run

# Run all tests
mvn test

# Run a single test class
mvn test -Dtest=ProductServiceTest

# Run a single test method
mvn test -Dtest=ProductServiceTest#getProductById_shouldCacheResult
```

## Architecture

Single-module Maven project under `com.example.caffeinecache`:

- **controller/** — REST endpoints: `ProductController` at `/api/products` (CRUD), `CacheController` at `/api/cache` (cache stats, introspection, manual eviction/refresh)
- **service/** — Business logic with Spring cache annotations (`ProductService`)
- **repository/** — Spring Data JPA interface with custom `findByCategory` query
- **entity/** — JPA entity (`Product` with timestamps)
- **dto/** — `ProductRequest` (with Jakarta validation) and `ProductResponse` (with entity conversion)
- **config/** — `CacheConfig` (Caffeine setup), `DataInitializer` (seeds 12 sample products on startup)
- **exception/** — `ProductNotFoundException` and `GlobalExceptionHandler` (standardized error responses)

## Caching Strategy

Three Caffeine caches configured in `CacheConfig`: `products`, `allProducts`, `productsByCategory`. All caches: initial capacity 100, max size 500, expire 10 min after write, stats recording enabled.

Cache annotations in `ProductService`:
- `@Cacheable` on reads (by id, by category, all products)
- `@CacheEvict` on create/delete (evicts list caches)
- `@CachePut` on update (updates single-product cache + evicts list caches via `@Caching`)

## Testing

Tests use H2 in-memory database (configured in `src/test/resources/application.properties`).

- **`ProductServiceTest`** — `@SpringBootTest` with Mockito-mocked repository; tests cache hit/miss, exception handling, and eviction on mutations.
- **`CacheIntegrationTest`** — `@SpringBootTest` against a real H2 database (no mocks); 27 tests verifying cache stats (hit/miss counts via Caffeine's native `CacheStats`), cross-cache eviction consistency, and list cache freshness after mutations.

## Database

PostgreSQL 16 via `docker-compose.yml`. Connection: `localhost:5432/productdb`, credentials `postgres/postgres`. Hibernate `ddl-auto=update` manages schema.
