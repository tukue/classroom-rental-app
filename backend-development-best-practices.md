# Backend Development Best Practices

Use this guide for backend changes to the Spring Boot web application. Preserve the existing console application, domain model, SQL migration process, and externally visible API contracts unless a feature explicitly requires a change.

## Feature branch workflow

Create a separate feature branch for each feature, based on the latest `main` branch. Do not start a feature from an old feature branch or a stale local copy of `main`.

1. Check `git status` first. Preserve, commit, or safely shelve any existing work before switching branches; never discard unreviewed changes.
2. Fetch the latest remote refs and fast-forward local `main`:

   ```bash
   git fetch origin
   git switch main
   git pull --ff-only origin main
   ```

3. Create and switch to a focused branch. Use the repository's `feature/` prefix and a short descriptive name:

   ```bash
   git switch -c feature/<short-feature-name>
   ```

4. Keep the branch focused on one feature. Immediately before opening a PR, rebase it onto the latest `origin/main`:

   ```bash
   git fetch origin
   git rebase origin/main
   ```

   Resolve conflicts in favor of the intended feature behavior, run the required checks again, and confirm the PR base is `main`. If rebasing an already-pushed branch rewrites published commits, do not force-push a shared branch; create a fresh branch from `origin/main`, replay only the feature's commits, and push that branch instead.

## Documenting substantial features

- For a substantial feature or a change to an architectural boundary, add a focused document under `docs/` describing the problem, scope, design, data/API changes, rollout or migration needs, and verification approach.
- Update `docs/architecture.md` when runtime flows, persistence adapters, transaction boundaries, or cross-component responsibilities change. Keep the architecture overview concise and link the focused feature document for details.
- Update the README when setup, operating behavior, API-visible behavior, or verification commands change. Avoid duplicating detailed design material in the README.
- Link new feature documentation from the relevant architecture or migration-plan section and verify relative Markdown links before opening the PR.

## Architecture and Spring Boot

- Keep REST controllers thin: validate HTTP input, call an application service, and map domain results to response DTOs. Do not put SQL, JPA entities, or business rules in controllers.
- Keep application services focused on use cases and business rules. Depend on domain repository interfaces rather than `EntityManager`, Hibernate entities, or Spring Data interfaces.
- Implement web persistence in `infrastructure.persistence.jpa`. Keep JPA entities and Hibernate-specific behavior out of the domain model.
- Use constructor injection for normal Spring dependencies. Follow existing `@PersistenceContext` patterns for `EntityManager` in persistence adapters.
- Use explicit transaction boundaries: read-only transactions for queries and transactions for writes. If a use case spans repositories, put the transaction boundary around the complete use case so partial writes cannot commit.
- Keep `spring.jpa.open-in-view=false`; fully map persistence results to domain objects/DTOs inside service or repository transaction boundaries.
- Preserve the console's JDBC adapters. Do not replace or rewire console persistence as part of web-only work.

## JPA and Hibernate

- Treat Hibernate as an ORM over the existing schema, not as the schema migration tool. Keep `spring.jpa.hibernate.ddl-auto=validate` and do not use `create`, `create-drop`, or `update`.
- Add schema changes as a new numbered SQL migration under `src/main/resources/db/migrations/` and register it in `SchemaMigrationRunner`. Never edit a migration that may already be applied; checksums intentionally detect that.
- Map only the relationships and columns needed by the use case. Prefer lazy relationships and explicit fetch joins/projections for read paths; avoid accidental N+1 queries and avoid returning entities from HTTP endpoints.
- Keep entity state encapsulated. Use a protected no-argument constructor for JPA and explicit constructors or controlled mutation methods for application writes.
- Use `@Version` for mutable web entities. Translate stale optimistic-lock failures to HTTP 409 with a safe reload-and-retry message. Add a PostgreSQL-backed concurrent-update test when adding/changing versioned behavior.
- Avoid broad cascades and implicit deletes. Preserve database foreign keys, unique constraints, exclusion constraints, and advisory-lock rules as final consistency safeguards.
- Flush writes where the application must translate a database/optimistic-lock failure before returning. Do not swallow persistence failures or expose SQL/database details to clients.
- Keep timestamps/time-zone types aligned with the PostgreSQL schema (`TIMESTAMPTZ` and `OffsetDateTime`) and preserve database-generated values where the schema owns them.

## Validation, API, and security

- Validate request DTOs with Bean Validation and retain service/domain validation for business invariants. Test missing, malformed, boundary, and invalid values, not just happy paths.
- Return stable response DTOs; do not serialize entities or expose password hashes, internal exception details, or implementation-specific Hibernate errors.
- Map expected conflicts (duplicate data, booking overlap, stale writes) to HTTP 409, missing resources to 404, invalid input to 400, and unexpected persistence failures to a safe 500 response with server-side diagnostics.
- Keep authorization explicit for every new route. Add each route to `EndpointAuthorizationTest` and check anonymous, staff, admin, unsupported-role, and CSRF behavior as applicable.
- Preserve password hashing, session invalidation, transaction-scoped PostgreSQL advisory locks, and last-enabled-admin protections when changing staff-account persistence.
- Never use the shared Neon/training database in tests. Use only the isolated PostgreSQL test database; keep secrets in ignored environment files and never log or commit them.

## Testing and pull-request gate

Add tests at the layer that owns the behavior:

- Domain and application-service tests for business rules and failure paths.
- Repository tests against isolated PostgreSQL for JPA mappings, migrations, constraints, transaction behavior, and concurrency. Mocks alone do not verify Hibernate or PostgreSQL semantics.
- MockMvc/API tests for DTO validation, status codes, safe error responses, and authorization.
- Frontend behavior tests for JavaScript changes and the Chromium workflow for end-to-end web behavior.

Before opening a pull request, run and pass the project checks:

```bash
bash scripts/verify-db.sh
node scripts/test-web-booking.cjs
bash scripts/verify-web-ui.sh
```

The Maven `verify` phase enforces **at least 92% line coverage** (stricter than the requested 90% minimum). The database verification script runs against an isolated PostgreSQL instance and measures coverage from a clean build. If the threshold fails, add meaningful tests for the changed behavior; do not lower or bypass the gate, exclude production code to hide uncovered lines, or claim success based only on `mvn test`.

Include the commands actually run and any unavailable checks in the PR description. Do not create a PR while required checks are failing or the coverage gate is below 92%.
