# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# Project: Logging Service

## Stack
Java 21, Spring Boot 3.2, Spring Data JPA, JJWT 0.12

## Build & Test
```bash
# All unit tests
mvn test

# Single test class
mvn test -Dtest=LogEntryServicePartialUpdateTest

# Single test method
mvn test -Dtest=LogEntryServicePartialUpdateTest#methodName

# Integration tests
mvn verify -P integration
```

App runs on port **8089**.

## Architecture

Partially hexagonal. The auth subdomain follows the pattern strictly; the rest uses a flat layered structure.

**Hexagonal (auth domain only):**
- `domain/auth/JwtValidator` — interface (port)
- `domain/auth/JwtValidatorImpl` — domain logic
- `adapter/in/http/AuthenticationFilter` — inbound adapter (OncePerRequestFilter)

**Flat layered (rest of app):**
- `controller/` — REST controllers (`LogEntryController`, `LogExportController`)
- `service/` — business logic (`LogEntryService`, `LogExportService`)
- `repository/` — Spring Data JPA repositories
- `entity/` — JPA entities
- `exception/` — custom exceptions + `GlobalExceptionHandler` (RestControllerAdvice)

New features should follow the hexagonal pattern (domain port → adapter), not the flat pattern.

## Environment Variables
```
JWT_SECRET          # JWT signing secret (required in prod; dev fallback exists)
JWT_ALLOWED_DOMAIN  # Email domain allowed to authenticate (default: jeavio)
```

Database defaults to `localhost:5432/test` (schema `test`, user `postgres`). Override via standard Spring datasource properties.

## Rules
- Constructor injection only — no field or setter injection
- No Lombok
- All monetary values as `BigDecimal`, never `double` or `float`
- All DB schema changes via Flyway migrations in `src/main/resources/db/migration/` — do **not** rely on `ddl-auto=update` for production changes

## Skills
See `.claude/skills/` — run `java-review.md` before any commit.

Available skills:
- **java-review** — `.claude/skills/java-review.md`
  `run java-review with file=<filename> java_version=21`
- **test-gen** — `.claude/skills/test-gen.md`
  `run generate-tests with file=<filename> method=<methodname>`

## Specs
See `docs/specs/` — always check for an existing spec before implementing a feature.

## Never
- Catch `Exception` directly — use specific exception types
- Apply `@Transactional` on private methods
- Hardcode environment config — use `application.properties` / environment variables
