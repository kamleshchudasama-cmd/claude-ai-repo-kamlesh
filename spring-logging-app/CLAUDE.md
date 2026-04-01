# Project: Logging Service

## Stack
Java 17, Spring Boot 3.2, Spring Data JPA, Flyway, PGVector

## Build
- Unit tests: `mvn test`
- Integration tests: `mvn verify -P integration`

## Architecture
Hexagonal architecture:
- Domain logic → `domain/`
- HTTP adapters → `adapter/in/http/`
- DB adapters → `adapter/out/persistence/`

## Rules
- Constructor injection only — no field or setter injection
- No Lombok
- All monetary values as `BigDecimal`, never `double` or `float`
- All DB changes via Flyway migrations in `src/main/resources/db/migration/`

## Skills
See `.claude/skills/` — run `java-review.md` before any commit.

## Specs
See `docs/specs/` — always check for an existing spec before implementing a feature.

## Never
- Catch `Exception` directly — use specific exception types
- Apply `@Transactional` on private methods
- Hardcode environment config — use `application.properties` / environment variables
