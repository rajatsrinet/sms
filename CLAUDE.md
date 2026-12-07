# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Workspace layout

The workspace root is **one Git repo** (monorepo), remote `origin` =
`https://github.com/rajatsrinet/sms.git`, default branch `main`. The project folders used to be separate
clones from the Azure DevOps project `sms-001`; their own `.git` folders were removed (2026-12-07), so
they no longer have separate histories or remotes. Run git commands from the root; one commit or branch
can span several projects.

| Folder | Purpose |
|--------|---------|
| `student-service/` | Spring Boot service: student profiles |
| `staff-service/` | Spring Boot service: staff profiles + phase-1 `schools` reference table |
| `sms-ui-app/` | React UI (the earlier Angular code is gone; the folder is reused for React) |
| `parent-service/` | Maven **parent POM only** (`com.sms:parent-service`): dependency versions, plugins (enforcer, Failsafe for `*IT`, JaCoCo), `scan` profile for the vulnerability scan. To be published to the Azure Artifacts feed `sms-maven` |
| `common-service/` | Shared **library** (`com.sms:common-service`, a jar, not a running service): token validation, role → permissions, tenancy, error format. Inherits from `parent-service`, published to `sms-maven` |
| `sms-ops/` | Operations: Entra scripts, tenant registry, Bicep, APIM policies. Only a placeholder README so far |
| `scripts/` | Local helper scripts (`local-db.ps1`, `local-db-setup.sql`) |
| `.claude/docs/` | Design doc and architecture diagrams (now committed with the code) |

Build chain: `parent-service` → `common-service` → each service (a service uses `parent-service` as its
`<parent>` and depends on `common-service`). Each Maven project is still built on its own (there is no
aggregator POM at the root); build and release in that order.

Not in this repo: `auth-service` (not used in phase 1 since login moved to Entra; becomes
`organization-service` in phase 2). The service template lives at `../sms-cookie-cutter`
(GitHub `SMS-001/cookie-cutter`); it is still on Boot 3.5.1 / Java 17 and must be moved to
`parent-service`.

Status (2026-12-07): `parent-service`, `common-service`, `student-service`, `staff-service` and
`sms-ui-app` are scaffolded, build and pass their tests. The monorepo has **no commits yet** (files are
only partly staged) and nothing is pushed. `parent-service` / `common-service` are only installed in the
local Maven repository (no pipeline has published them to the `sms-maven` feed yet). Entra, Key Vault,
Helm charts and pipelines do not exist yet; see section 14.1 of the design doc.

## Design source of truth

`.claude/docs/system-architecture-and-design.md` holds every architecture decision, the data
models, endpoints, permission matrix, flows and implementation order. Read the relevant section
before changing a service, and update the doc when a decision changes.

## Architecture rules that cut across services

- **Stack:** Java 21, Spring Boot 4.0.0, Maven, Spring Security OAuth2 Resource Server, Spring Data
  JPA, PostgreSQL with Flyway (`ddl-auto: validate`), one database per service. UI: Vite + React 18 +
  TypeScript, MSAL, Bootstrap 5.
- **Services inherit from `com.sms:parent-service`** (from the Azure Artifacts feed `sms-maven`,
  `<relativePath/>`) and depend on `common-service`. Versions are managed in the parent; don't put
  versions on managed dependencies in a service POM. Shared code in `common-service` is infrastructure
  only (security, tenancy, error format), never entities or business logic.
- **Authentication is Entra External ID.** No service stores passwords or issues tokens. Services
  validate Entra access tokens (issuer + audience `api://sms-app`) themselves; APIM also validates them.
- **Authorization comes from the token only:** `roles` (app role) is mapped to permissions by
  `RolePermissions` in `common-service`; check permissions with `@PreAuthorize("hasAuthority('…')")`,
  not role names. Services never call each other to authorize a request. Keep the UI's
  `permissions.ts` in sync with `RolePermissions`.
- **Multi-tenancy:** a subscription (tenant) contains many schools. Every business table has
  `subscription_id` (Hibernate `@TenantId`, from the `sms_subscription` claim) and `school_id`
  (from `sms_school`, or the validated `X-School-Id` header for `SUBSCRIPTION_ADMIN`). Never take
  the subscription from a request body or header. Claim names are configurable
  (`sms.security.claims.*`) because Entra may prefix custom attributes.
- **User id is the Entra `oid`** (`user_id` column). Profiles are created by email as
  `PENDING_LOGIN` and linked to the `oid` on the user's first `/me` call.
- **Phase 1 provisioning is manual:** Entra accounts, app roles and attributes are set by operator
  scripts (`sms-ops`). Don't build Microsoft Graph calls into services unless asked; that is phase 2.
- **API paths:** `student-service` → `/sms/student/**`; `staff-service` → `/sms/staff/**` and
  `/sms/schools`. `/actuator/health/**` is for Kubernetes probes and is not published in APIM.
  `/v3/api-docs` (springdoc) is what the pipeline imports into APIM.
- **School scope:** school-level users get their school from the token and the `X-School-Id` header
  is ignored. Subscription admins pick a school with the header (none = all schools, lists only).
  `staff-service` checks the header against its `schools` table (403 if foreign); `student-service`
  cannot (it has no schools table), which is a documented phase-1 limitation.
- **New endpoints** follow the existing pattern: `@PreAuthorize("hasAuthority('...')")`, a
  `SmsPrincipal` controller parameter, entities with `@TenantId subscriptionId`, school filtering in
  the service via `SchoolScope`, and an integration test for tenant isolation and school scope.
- **Database and Azure resource config live in Azure Key Vault** (one vault per environment,
  `kv-sms-dev` / `kv-sms-test` / `kv-sms-prod`, DR vaults `kv-sms-test-dr` / `kv-sms-prod-dr`): DB url / username / password, Entra issuer and audience, Application
  Insights connection string, later Service Bus. Services read it directly through the Spring Cloud
  Azure Key Vault property source with Workload Identity, enabled by the `azure` Spring profile. Do
  not copy secrets into Kubernetes Secrets, env vars, Helm values, pipeline variables or
  `application.yml`.
  - Secret names are kebab-case and prefixed by service: `student-db-url`, `staff-db-password`,
    shared ones `entra-issuer`, `entra-audience`, `appinsights-connection-string`.
  - `application.yml` keeps local defaults (`${DB_URL:jdbc:postgresql://localhost:5432/...}`);
    `application-azure.yml` maps the Key Vault secrets (template in the cookie-cutter).
  - Plain config only: `SPRING_PROFILES_ACTIVE=azure` and `AZURE_KEYVAULT_ENDPOINT`.
  - Each service has its own managed identity with *Key Vault Secrets User* limited to its secrets.
  - Non-secret behaviour settings (`sms.security.claims.*`, log levels) stay in `application.yml`.
- **Deployment:** services on AKS behind Azure API Management (internal only); UI on Azure App
  Service (Web App) with runtime `public/config.json` (public values only); PostgreSQL Flexible
  Server; Key Vault via Workload Identity; pipelines per repo in Azure DevOps. Infrastructure
  (including the vault, role assignments and federated credentials) is Bicep in `sms-ops`.
- **Network (design §10.2):** Azure Front Door Premium + WAF is the only public entry and serves UI
  (`/*`) and API (`/sms/*`) on one hostname, so the UI keeps a relative `apiBaseUrl` and Azure needs no
  CORS. APIM (Standard v2), Web App, AKS (private cluster), PostgreSQL, Key Vault and ACR are private
  (Private Link / private endpoints). Hub-and-spoke VNets (hub `10.10.0.0/22`, prod `10.20.0.0/16`,
  dev `10.30.0.0/16`, test `10.40.0.0/16`; DR hub `10.11.0.0/22`, prod-dr `10.21`, test-dr `10.41`); all egress through Azure Firewall with an FQDN allow-list, so a new outbound
  dependency of a service (e.g. a new external API) needs a firewall rule in `sms-ops`.
- **Environments (design §10):** dev, test, prod, each with its own spoke, AKS, APIM, PostgreSQL, Key Vault
  and Entra External ID tenant; the same image tag is promoted dev → test → prod.
- **HA / DR (design §10.3):** test and prod are zone redundant and have a pilot-light DR region (PostgreSQL
  cross-region replica, ACR geo-replica, `kv-sms-<env>-dr`); prod targets RTO 4 h / RPO 15 min. Failover is
  rehearsed in test every quarter before prod. Keep services
  **stateless** (no local files, sessions or persistent volumes) and free of region / server names, so
  the same image runs in either region with only `AZURE_KEYVAULT_ENDPOINT` changed.
- **CI/CD (design §17):** one pipeline per repo, built from shared templates in a `sms-pipelines` repo
  (planned, not created yet); federated service connections, no secrets in Azure DevOps; security gates
  (gitleaks, SAST, `-Pscan` / `npm audit`, Trivy, PSRule/Checkov, ZAP on test); the same image digest is
  promoted dev → test → prod. APIM: instance in the infra `platform` layer, shared policies/backends in an
  `apim-config` pipeline (`sms-ops/apim/`), each API imported by its service's CD stage after the Helm
  deploy. Keep APIM policies at global / API level, never per operation.

## Commands

Java 21+ (Java 25 is installed and works), Maven 3.9 or the `./mvnw` wrapper in each Java project, Node 20,
Docker. Run each command inside the project's folder (e.g. `cd student-service`), not the repo root.

**First time, in this order** (the services resolve both from the local Maven repository):

```bash
cd parent-service && ./mvnw install
cd common-service && ./mvnw install        # runs its 18 unit tests
```

After changing `parent-service` or `common-service`, install it again before building the services.

| Repo | Run | Test |
|------|-----|------|
| `student-service` (port 8082) | `docker compose up -d` (PostgreSQL on **5434**), then `./mvnw spring-boot:run` | `./mvnw verify` |
| `staff-service` (port 8083) | `docker compose up -d` (PostgreSQL on **5435**), then `./mvnw spring-boot:run` | `./mvnw verify` |
| `sms-ui-app` (port 5173) | `npm install`, `npm run dev` | `npm test`, `npm run typecheck`, `npm run build` |

- The compose ports avoid 5432 because a native PostgreSQL already runs on this machine.
- **Integration tests are `*IT` classes**, run by Failsafe during `verify` (not by `mvn test`), with
  Testcontainers PostgreSQL. They need Docker Desktop running and skip themselves otherwise, which
  looks like a passing build with `Tests run: 0`; check the count.
- Single test: `./mvnw verify -Dit.test=StudentApiIT#adminRegistersAStudentInTheirOwnSchool` (a unit
  test: `./mvnw test -Dtest=ClassName#method`). UI: `npx vitest run src/test/menu.test.ts`.
- Dependency vulnerability scan (CI): `./mvnw verify -Pscan`.
- Image: `./mvnw verify && docker build -t student-service .` (the Dockerfile copies `target/*.jar`).
- The services start without Azure. `SMS_ENTRA_ISSUER` defaults to a placeholder, so a real token cannot
  be validated until it points at the dev External ID tenant (a malformed token then returns 500
  instead of 401 because the issuer keys cannot be fetched). `public/config.json` of the UI also holds
  placeholders until the `sms-app` registration exists.
- With the `azure` profile (`SPRING_PROFILES_ACTIVE=azure`, after `az login`, plus
  `AZURE_KEYVAULT_ENDPOINT`) the services read the database and Entra settings from `kv-sms-dev`.
  Tests never use Key Vault.

Service tests use `spring-security-test` `jwt()` with the SMS claims. That bypasses the token
converter, so the tests pass `.authorities(RolePermissions.forRoles(...))` themselves (`TestTokens`).

Test layers in each service (all run by `./mvnw verify`; the first three need no Docker):
- `*ServiceTest`: Mockito unit tests of the service logic (strict stubs; create a mock *before* the
  `when(...)` that uses it, Mockito cannot nest stubbing).
- `*RequestValidationTest`: Jakarta Validation rules of the request records.
- `*ControllerTest`: `@WebMvcTest` with `@ImportAutoConfiguration({SmsSecurityAutoConfiguration,
  SmsWebAutoConfiguration})`, a nested `@TestConfiguration @EnableWebSecurity` (the slice does not load
  Spring Security's web setup), `@MockitoBean` for the service and for `JwtDecoder`. They check who may
  call what, 401/403/400/409/404, and that the controller receives the right `SmsPrincipal`.
- `*ApiIT`: whole service on PostgreSQL (Testcontainers): tenant isolation, school scope, Swagger document.

**Swagger / OpenAPI:** springdoc serves `/v3/api-docs` and `/swagger-ui.html` (public). Document every
new operation with `@Operation`, `@ApiResponse` (use `ApiError` as the error schema), `@Schema` with a
description and example on request/response records, the `X-School-Id` header as a `@Parameter` where it
applies, and mark the `SmsPrincipal` controller parameter `@Parameter(hidden = true)` or it leaks into the
docs. The `*ApiIT` Swagger test asserts the document; extend it with the new operation.

**Local vs cloud database (VS Code):** `.vscode/launch.json` has `<service> (port)` (local Docker PostgreSQL,
starts compose first) and `<service> - CLOUD (Key Vault)` (profile `azure`; needs `az login` and the vault URI).
If a service fails with "Connection refused" locally, Docker Desktop is not running.
