# Authentication and authorization requirements

Status: session authentication, role authorization, and administrator-managed staff accounts implemented.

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
- Cookies use HttpOnly and Secure, with a configurable SameSite policy and session idle timeout.
  Local HTTP requires the explicit `SESSION_COOKIE_SECURE=false` override.
- STAFF and ADMIN can register customers, search rooms, create bookings, and view schedules.
  Only ADMIN can create, update, or delete classrooms. Unsupported routes and methods are denied.
- The frontend loads its own account before showing classroom management controls. Staff retain
  classroom browsing and booking actions. Server-side checks enforce permissions independently.
- There are no default credentials. Administrators can create accounts, reset passwords, and
  enable or disable accounts; password and enabled-status changes revoke registered sessions.
- The last enabled administrator cannot be disabled, and administrators cannot disable their own account.
- Login attempts are throttled in memory by normalized username and remote address. Five failures
  within 15 minutes temporarily block that pair for 15 minutes; successful login clears its state.
  Responses stay generic, and expired entries are removed. When the bounded tracker is full,
  new untracked login keys are rejected until space becomes available rather than evicting a block.

Restrict access to trusted users until deployment hardening is complete.

## How authentication is implemented

Spring Security checks requests before they reach the existing controllers and application
services. Successful login creates a server-side session; the browser sends its session cookie
on later requests. Credentials and authentication tokens are not stored in browser local storage.

| Component | Responsibility |
| --- | --- |
| `AccountStore` | Implements `UserDetailsService`; loads normalized email logins, encoded passwords, roles, and enabled status from PostgreSQL through Hibernate/JPA. |
| `AccountConfig` | Supplies the delegating password encoder used to create and verify BCrypt password hashes. |
| `AdminBootstrap` | Provisions the first administrator only when explicitly configured and the account table is empty. Incomplete settings fail before database access. |
| `AccountManagementService` | Applies account lifecycle changes, protects the last enabled administrator, and expires sessions after password/status changes. |
| `AdminAccountController` | Exposes admin-only account listing, creation, password reset, and enabled-status endpoints. |
| `WebSecurityConfig` | Configures form login, explicit staff/admin endpoint permissions, deny-by-default routing, session handling, CSRF, cache protection, and JSON access failures. |
| `SessionController` | Exposes the current account and the CSRF token metadata needed by the browser. |
| `app.js` | Adds CSRF tokens to writes, submits logout, and returns users to login after session loss. |

### Login and logout flow

1. An unauthenticated browser navigation reaches Spring Security's built-in login page.
2. The form submits the email login, password, and CSRF token to `POST /login`.
3. Spring authenticates the account through `AccountStore` and the password encoder. Disabled
   accounts cannot log in. Failures reach `/login?error` with the same generic message.
4. Successful login rotates the session identifier and redirects to `/`.
5. The frontend obtains a fresh CSRF token after login and includes it on business writes.
6. The Log out button submits `POST /logout` with a CSRF token. Spring invalidates the session
   and redirects to `/login?logout`.

The generated error page remains registered when customizing authentication failures so a
failed login displays its message rather than redirecting back to the plain login page.

### Authentication endpoints

| Method and path | Access | Behavior |
| --- | --- | --- |
| `GET /login` | Public | Renders the built-in login form. |
| `POST /login` | Public, CSRF required | Authenticates credentials and establishes a session. |
| `GET /api/auth/csrf` | Public | Returns `headerName`, `parameterName`, and `token` for the current session. |
| `GET /api/auth/me` | Authenticated | Returns only `username` and `roles`. |
| `POST /logout` | Session logout, CSRF required | Invalidates the current session. |
| `GET /api/admin/accounts` | ADMIN | Lists account email, role, enabled state, and creation time; never returns password hashes. |
| `POST /api/admin/accounts` | ADMIN, CSRF required | Creates a STAFF or ADMIN account with a validated password. |
| `PUT /api/admin/accounts/{username}/password` | ADMIN, CSRF required | Resets the password and expires that account's active sessions. |
| `PATCH /api/admin/accounts/{username}/enabled` | ADMIN, CSRF required | Enables or disables the account; disabling expires its active sessions. |

Protected API requests without a session receive JSON `401`. Denied requests and invalid
CSRF tokens receive JSON `403`; CSRF validation can run before authentication checks.
If a write receives `403`, the frontend checks the current account before deciding whether
to return to login. Authentication and CSRF responses have cache prevention headers.

### Configuration

| Setting | Purpose |
| --- | --- |
| `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD` | Explicit one-time administrator provisioning; remove them after successful setup. |
| `SESSION_TIMEOUT` | Session idle lifetime. |
| `SESSION_COOKIE_SECURE` | Controls HTTPS-only session cookies; local HTTP needs an explicit override. |
| `SESSION_COOKIE_SAME_SITE` | Optional override of the session cookie's SameSite policy. |
| `app.security.login-throttling.max-failures` | Failed attempts in the window before a temporary block (default `5`). |
| `app.security.login-throttling.failure-window` | Time window for counting failures (default `15m`). |
| `app.security.login-throttling.block-duration` | Temporary block duration (default `15m`). |
| `app.security.login-throttling.max-tracked-keys` | Maximum in-memory username/address entries (default `10000`). |

`application.properties` defines these settings. Cookies are HttpOnly. Sessions are held in
application memory, so a restart ends existing sessions; multiple application instances need
a shared session store.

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
| List and create accounts; assign STAFF/ADMIN at creation | Deny | Deny | Allow |
| Reset account passwords | Deny | Deny | Allow |
| Enable or disable accounts | Deny | Deny | Allow |

Unknown endpoints and HTTP methods are denied by default. The login page and explicit
public assets remain available without a session. Hiding a frontend control is not an
authorization check; account-management API routes independently require ADMIN.

### Endpoint enforcement

| Method and path | Required role |
| --- | --- |
| `GET /`, `GET /index.html`, `GET /api/auth/me` | STAFF or ADMIN |
| `GET /api/customers`, `POST /api/customers` | STAFF or ADMIN |
| `GET /api/classrooms`, `GET /api/equipment` | STAFF or ADMIN |
| `GET /api/rooms/search`, `POST /api/bookings`, `GET /api/bookings/upcoming` | STAFF or ADMIN |
| `POST /api/classrooms`, `PUT /api/classrooms/{id}`, `DELETE /api/classrooms/{id}` | ADMIN |
| `GET /api/admin/accounts`, `POST /api/admin/accounts` | ADMIN |
| `PUT /api/admin/accounts/{username}/password`, `PATCH /api/admin/accounts/{username}/enabled` | ADMIN |

Permissions are checked in the security filter chain before controllers and application
services run. ADMIN is included explicitly wherever STAFF is permitted. The role comes
from the authenticated account, never from request bodies, headers, or hidden controls.
Logout requires an authenticated session and a valid CSRF token.

The frontend obtains its roles from `/api/auth/me`. The classroom creation form starts hidden;
only administrators see it and the Edit/Delete actions. Staff can still browse classrooms and
start bookings. Role-aware display does not grant permission to an API operation.

Session registry revocation expires existing sessions after password resets or account disabling.
Disabling the current administrator and disabling the last enabled administrator are rejected.
The privileged local console continues to use the same services independently of web roles.

## Functional requirements

| ID | Requirement | Status | Acceptance criteria |
| --- | --- | --- | --- |
| AUTH-01 | Separate login identity from business records. | Implemented | Registering a customer or creating a booking contact never creates an account or grants access. |
| AUTH-02 | Normalize and uniquely identify account logins. | Implemented | Trim surrounding whitespace, lowercase consistently, validate email format, and reject duplicate normalized emails. |
| AUTH-03 | Store passwords securely. | Implemented | Persist only encoded hashes; verify through Spring's password encoder; reject passwords outside the supported limits without truncation. Never return hashes in API responses. |
| AUTH-04 | Provision the first administrator explicitly. | Implemented | No default credentials; only an empty account table permits provisioning; concurrent startup creates at most one first admin; restart never changes an existing password or role. Incomplete bootstrap settings fail before accessing the database. Remove bootstrap credentials after successful provisioning. |
| AUTH-05 | Authenticate enabled accounts. | Implemented | Valid credentials establish a session; invalid credentials and unknown accounts return the same generic failure; disabled accounts cannot log in. |
| AUTH-06 | Expose the current authenticated identity. | Implemented | Authenticated users can read their own login and roles; anonymous requests receive JSON `401`; responses contain no password or hash. |
| AUTH-07 | End sessions on logout. | Implemented | Logout requires POST and a valid CSRF token; the session is invalidated and cannot access protected resources afterward. |
| AUTH-08 | Enforce the permission matrix. | Implemented | Anonymous access is rejected; staff cannot administer classrooms or accounts; administrators can perform those operations; denied requests cause no business writes. |
| AUTH-09 | Provide a minimal login experience. | Implemented | Unauthenticated page navigation reaches the login screen; successful login opens the application; session expiry returns the user to login; errors are clear and generic. |
| AUTH-10 | Attribute web bookings to the authenticated operator. | Planned | Store a server-derived account reference separately from the booking contact. Request-supplied creator identities cannot override it. Preserve historical bookings with unknown attribution. |
| AUTH-11 | Support administrator-managed accounts. | Implemented | Only admins can list/create accounts, assign STAFF/ADMIN at creation, reset passwords, or enable/disable accounts. No public registration or client-selected privileges are accepted. |
| AUTH-12 | Apply account changes to existing access. | Implemented | Disabling an account or resetting its password expires active sessions. An administrator cannot disable their own account or the last enabled administrator. |


## Session and request security

| ID | Requirement | Acceptance criteria |
| --- | --- | --- |
| SEC-01 | Use server-side sessions. | Keep session identifiers in cookies; do not store authentication credentials or tokens in browser local storage. Rotate the session identifier after login. |
| SEC-02 | Configure session lifetime and cookies. | Use a configurable idle timeout, initially 30 minutes. Production cookies use `HttpOnly`, `Secure`, and a configured SameSite policy; any local HTTP override is explicit. |
| SEC-03 | Keep CSRF protection enabled. | Login, logout, and state-changing requests reject missing/invalid tokens. The frontend obtains fresh tokens after login/logout and sends them with writes. GET requests do not change business data. |
| SEC-04 | Keep frontend and API on the same origin. | Do not enable broad credentialed cross-origin access. Any future cross-origin client requires an explicit origin policy. |
| SEC-05 | Return consistent access failures. | Protected API requests without a valid session return JSON `401`; authenticated users without permission receive JSON `403`. CSRF failures may return JSON `403` before authentication checks. Page navigation may redirect to login. |
| SEC-06 | Protect credentials and account responses. | Use HTTPS in production; never log passwords, password hashes, session cookies, or CSRF tokens; authenticated account responses must not be cached. |
| SEC-07 | Limit authentication abuse. | Configurable temporary throttling blocks a normalized username/address pair after repeated failures. Expiry and successful-login recovery are documented and tested without exposing whether an account exists. |
| SEC-08 | Preserve migration and data integrity. | Add new migrations rather than rewriting applied migrations; verify clean installation, upgrade, repeat startup, and preservation of existing records. |

### Browser content restrictions

The security filter chain sends an enforced `Content-Security-Policy` on login and API
responses, including access failures:

```text
object-src 'none'; base-uri 'self'; frame-ancestors 'none'; form-action 'self'
```

This blocks embedded plugin content, external base URLs, framing by any origin, and form
submissions to other origins. Existing same-origin login and logout forms remain supported.
This is a partial policy: scripts and styles remain unrestricted because the current UI uses
inline event handlers and styles. A strict script policy requires a separate frontend change;
this increment does not claim complete protection against cross-site scripting.

## Gradual delivery and acceptance gates

Complete and review each increment independently. Planned work is not implied by the presence
of a role, database column, or configuration setting.

| Increment | Feature | Status |
| --- | --- | --- |
| 1 | Account storage and first-admin provisioning | Implemented |
| 2 | Session login, current-account endpoint, logout, and built-in login screen | Implemented |
| 3 | Endpoint authorization and role-aware controls | Implemented |
| 4 | Authenticated booking attribution | Planned |
| 5 | Administrator account management and session revocation | Implemented |
| 6 | Login throttling and deployment hardening | Login throttling implemented; deployment hardening remains planned |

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
