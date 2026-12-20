---
paths:
  - "pom.xml"
  - "src/main/resources/**"
  - "src/test/resources/**"
---

# Configuration rules

- Add a dependency only when the current increment needs it, and prefer Spring Boot starters with versions managed by the parent.
- Never put real secrets in properties files. Development defaults must be clearly named (for example `app.jwt.secret` with a dev-only value) and overridable.
- Test-specific settings go in `src/test/resources`, not in the main properties.
- Keep the H2 console disabled unless an increment explicitly requires it.
