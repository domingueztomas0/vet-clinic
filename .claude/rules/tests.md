---
paths:
  - "src/test/**/*.java"
---

# Test rules

- Every completion criterion of the increment must be covered by at least one test.
- Pure logic (for example the state machine) gets plain JUnit 5 unit tests without a Spring context.
- HTTP behavior gets integration tests with `@SpringBootTest` and MockMvc, asserting status code and JSON body.
- Test names describe the behavior, for example `returns409WhenPayingWithNonZeroBalance`.
- Tests are independent: each test creates the data it needs and does not depend on execution order.
- Use the shared test helper for authentication tokens once it exists. Do not hard-code JWTs.
