---
paths:
  - "src/main/java/**/*.java"
---

# Production code rules

- Constructor injection only (no field `@Autowired`). Dependencies are `private final`.
- Controllers stay thin: validate input with `@Valid`, call a service, map to a response DTO. No business logic in controllers.
- Business rules and `@Transactional` boundaries live in services.
- Throw the shared exceptions from the `common` package (not found, conflict) instead of returning error responses by hand.
- Use Bean Validation annotations on request DTOs for field-level checks.
- Repositories use Spring Data method names or JPQL. No native SQL.
- Keep the code free of `TODO` comments and commented-out code.
