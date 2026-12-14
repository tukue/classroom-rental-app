# Authentication and authorization requirements

Status: account foundation and basic session authentication implemented; role-specific authorization pending.

## Purpose and scope

Provide individual staff and administrator access to the classroom booking web application.
Staff manage bookings on behalf of customers. Customers and booking contacts remain business
records and do not receive login access automatically.

Implement one feature at a time using the existing Spring Boot, JDBC, and PostgreSQL stack.
Keep the design simple: server-side sessions, two roles, and explicit endpoint permissions.
Each increment must have focused acceptance tests before the next increment begins.

## Current implementation

- Migration V3 creates `staff_accounts` without modifying existing customer or booking data.
- Accounts have a normalized unique email login, password hash, `STAFF` or `ADMIN` role,
  enabled status, and creation timestamp.
- Passwords use Spring Security's delegating password encoder with BCrypt for new hashes.
- Account creation requires at least 15 password Unicode code points and no more than 72 UTF-8 bytes.
- Optional first-admin provisioning uses `BOOTSTRAP_ADMIN_EMAIL` and
  `BOOTSTRAP_ADMIN_PASSWORD`. It runs only when the account table is empty, uses a transaction
  and database lock, and never resets an existing account.
- Spring Security provides the built-in `/login` page, server-side sessions, and CSRF-protected `POST /logout`.
- `GET /api/auth/me` returns the authenticated username and roles; `GET /api/auth/csrf` provides a session CSRF token.
- Application pages and APIs require login. API failures return JSON `401`/`403`; browser navigation redirects to login.
- The frontend includes CSRF tokens on writes and returns to login when a session is lost.
- Cookies default to HttpOnly, Secure, and SameSite=Lax, with a configurable 30-minute idle timeout.
  Local HTTP requires the explicit `SESSION_COOKIE_SECURE=false` override.
- There are no default credentials. STAFF and ADMIN currently share access to existing operations;
  the permission matrix below is the target for the next increment.

Restrict access to trusted users until role-specific authorization and login abuse controls are implemented.

## Roles and permissions

Administrators receive all staff permissions. Every user must have an individual account;
shared staff credentials are not supported.

| Capability | Anonymous | STAFF | ADMIN |
| --- | --- | --- | --- |
| Access login screen and required assets | Allow | Allow | Allow |
| Obtain a CSRF token and submit login | Allow | Allow | Allow |
| Read own authenticated account | Deny | Allow | Allow |
| Log out of own session | Deny | Allow | Allow |
| List and register customers | Deny | Allow | Allow |
| List classrooms and equipment | Deny | Allow | Allow |
| Search available classrooms | Deny | Allow | Allow |
| Create bookings | Deny | Allow | Allow |
| View upcoming schedules for all customers/classrooms | Deny | Allow | Allow |
| Create, update, and delete classrooms | Deny | Deny | Allow |
| Create accounts and manage roles/enabled status | Deny | Deny | Allow |

Unknown endpoints and HTTP methods must be denied by default. Allow public assets through
an explicit allowlist. Hiding a frontend control is not an authorization check.

## Functional requirements

| ID | Requirement | Acceptance criteria |
| --- | --- | --- |
| AUTH-01 | Separate login identity from business records. | Registering a customer or creating a booking contact never creates an account or grants access. |
| AUTH-02 | Normalize and uniquely identify account logins. | Trim surrounding whitespace, lowercase consistently, validate email format, and reject duplicate normalized emails. |
| AUTH-03 | Store passwords securely. | Persist only encoded hashes; verify through Spring's password encoder; reject passwords outside the supported limits without truncation. Never return hashes in API responses. |
| AUTH-04 | Provision the first administrator explicitly. | No default credentials; only an empty account table permits provisioning; concurrent startup creates at most one first admin; restart never changes an existing password or role. Incomplete bootstrap settings fail before accessing the database. Remove bootstrap credentials after successful provisioning. |
| AUTH-05 | Authenticate enabled accounts. | Valid credentials establish a session; invalid credentials and unknown accounts return the same generic failure; disabled accounts cannot log in. |
| AUTH-06 | Expose the current authenticated identity. | Authenticated users can read their own login and roles; anonymous requests receive JSON `401`; responses contain no password or hash. |
| AUTH-07 | End sessions on logout. | Logout requires POST and a valid CSRF token; the session is invalidated and cannot access protected resources afterward. |
| AUTH-08 | Enforce the permission matrix. | Anonymous access is rejected; staff cannot administer classrooms or accounts; administrators can perform those operations; denied requests cause no business writes. |
| AUTH-09 | Provide a minimal login experience. | Unauthenticated page navigation reaches the login screen; successful login opens the application; session expiry returns the user to login; errors are clear and generic. |
| AUTH-10 | Attribute web bookings to the authenticated operator. | Store a server-derived account reference separately from the booking contact. Request-supplied creator identities cannot override it. Preserve historical bookings with unknown attribution. |
| AUTH-11 | Support administrator-managed accounts. | Only admins can create accounts, assign supported roles, or enable/disable accounts. No public registration or client-selected privileges are accepted. |
| AUTH-12 | Apply account changes to existing access. | Disabling an account, changing its role, or resetting its password revokes its active sessions. Prevent disabling or demoting the last enabled administrator. |

## Session and request security

| ID | Requirement | Acceptance criteria |
| --- | --- | --- |
| SEC-01 | Use server-side sessions. | Keep session identifiers in cookies; do not store authentication credentials or tokens in browser local storage. Rotate the session identifier after login. |
| SEC-02 | Configure session lifetime and cookies. | Use a configurable idle timeout, initially 30 minutes. Production cookies use `HttpOnly`, `Secure`, and `SameSite=Lax`; any local HTTP override is explicit. |
| SEC-03 | Keep CSRF protection enabled. | Login, logout, and state-changing requests reject missing/invalid tokens. The frontend obtains fresh tokens after login/logout and sends them with writes. GET requests do not change business data. |
| SEC-04 | Keep frontend and API on the same origin. | Do not enable broad credentialed cross-origin access. Any future cross-origin client requires an explicit origin policy. |
| SEC-05 | Return consistent access failures. | Protected API requests without a valid session return JSON `401`; authenticated users without permission receive JSON `403`. CSRF failures may return JSON `403` before authentication checks. Page navigation may redirect to login. |
| SEC-06 | Protect credentials and account responses. | Use HTTPS in production; never log passwords, password hashes, session cookies, or CSRF tokens; authenticated account responses must not be cached. |
| SEC-07 | Limit authentication abuse. | Add configurable login throttling with documented limits and recovery behavior. Test repeated failures and recovery without exposing whether an account exists. |
| SEC-08 | Preserve migration and data integrity. | Add new migrations rather than rewriting applied migrations; verify clean installation, upgrade, repeat startup, and preservation of existing records. |

## Gradual delivery and acceptance gates

Complete and review each increment independently. Planned work is not implied by the presence
of a role, database column, or configuration setting.

| Increment | Feature | Status | Acceptance gate |
| --- | --- | --- | --- |
| 1 | Account storage and first-admin provisioning | Implemented | Password validation/hash tests and isolated PostgreSQL provisioning/migration tests pass. |
| 2 | Session login, current-account endpoint, logout, and minimal login screen | Basic implementation verified, including browser workflow | Successful/failed login, disabled account, session rotation, CSRF, logout, and expiry tests pass. |
| 3 | Endpoint authorization and role-aware controls | Planned | Permission matrix is tested through the real security filter chain, including denied writes and unknown routes. |
| 4 | Authenticated booking attribution | Planned | Spoofed account fields cannot override the operator; actor and booking are saved atomically; existing booking contacts and historical records remain intact. |
| 5 | Administrator account management and session revocation | Planned | Staff cannot manage accounts; role/disable/password changes revoke sessions; last-admin protection is tested. |
| 6 | Login throttling and deployment hardening | Planned | Abuse limits, production cookies/HTTPS, safe logging, and supported session deployment are verified. |

For each increment, run relevant regression tests and the required coverage checks. Changes
to persistence must run against isolated PostgreSQL. Login UI changes require browser flow
verification. Never use development/customer data for destructive integration tests.

## Deployment boundaries

- The initial session design targets one application instance. Multiple instances require a
  shared session store before deployment; in-memory sessions are lost on restart.
- The console remains a privileged local administration tool. Restrict its execution and
  database credentials; web authentication does not secure direct console/database access.
- Do not expose the service to untrusted users before login, authorization, CSRF protection,
  and login abuse controls are complete.
- Keep schema migration permissions separate from runtime database permissions before
  production deployment.

## Deferred scope

Customer self-service, public account registration, company membership, password recovery,
MFA, SSO, JWT access tokens, and audit history are separate features. Customer access would
require a new ownership/membership policy and authorization tests across all customer data.
Review administrator MFA and the password recovery process before production release.

## Basic session increment verification

- Isolated PostgreSQL `bash scripts/verify-db.sh`: 241 tests run, 0 failures, 0 errors,
  1 intentionally skipped connection test; Maven verify passed with 93.58% line coverage.
- `node scripts/test-web-booking.cjs`: 25 checks passed, including CSRF forwarding,
  token-fetch failure recovery, and return to login on lost sessions.
- Real security-filter tests cover successful and failed login, disabled/unknown accounts,
  session ID rotation, safe identity responses, CSRF rejection, and logout invalidation.
- Real HTTP/database tests log in through Spring Security and retain concurrency/restart checks.
- The initial Chromium walkthrough could not start because this environment lacked `libnspr4.so` and `libnss3.so`.
  The updated browser runner uses isolated bootstrap credentials and verifies login/logout.
- Role-based authorization, account administration, booking attribution, and throttling remain separate work.

Merge verification against main (2026-12-14): `bash scripts/verify-db.sh` passed with
248 tests run, 0 failures, 0 errors, 1 intentionally skipped connection test, and 93.54%
line coverage. All 26 frontend checks passed. This includes the permanent customer number
V2 migration, staff account V3 migration, and both feature regression suites.

Login failure redirect follow-up (2026-12-14): reproduced the CI browser timeout and fixed
registration of the generated `/login?error` page while preserving generic authentication
failures. The regression test now follows the redirect for invalid, unknown, and disabled
accounts and checks the rendered error page. Browser checks wait for the loaded error page
and include credential-free navigation diagnostics on failure.

Verification: isolated PostgreSQL Maven verify passed with 249 tests run, 0 failures,
0 errors, 1 intentionally skipped connection test, and 93.56% line coverage. All 26 frontend
checks and the complete Chromium workflow passed, including failed/successful login,
booking conflict recovery, reload persistence, customer numbering, and logout. Chromium's
missing runtime libraries were supplied from temporary files for this local verification.
