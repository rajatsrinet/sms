# School Management System — Architecture and Design

This document describes the overall architecture of the School Management System (SMS): the
microservices and repositories, the multi-client (subscription → schools) model, how users log in
with Microsoft Entra External ID, how a user's role decides **which menus they see** and **which
operations they can perform**, and how everything is deployed on Azure.

## 0. Decisions (revision 10)

| Topic | Decision |
|-------|----------|
| Architecture | Microservices, one Git repo per service in Azure DevOps project `sms-001` (§2.1). |
| Services (phase 1) | **`student-service`**, **`staff-service`**. No `auth-service` (see §2.1 and §15). |
| Identity / login | **Microsoft Entra External ID** (one external tenant owned by us), OAuth2 / OpenID Connect. Supports local accounts we create *and* federation with a client's own Entra ID / Google / OIDC / SAML. |
| User type / role | **Entra app roles** (`roles` claim). |
| Subscription / school of a user | **Entra custom user attributes** emitted as token claims (`sms_subscription`, `sms_school`). |
| Authorization | **Each service checks the Entra token itself** using the shared `common-service` library: role → permissions, tenant and school scope. No call to any other service per request or at login. |
| User provisioning | **Phase 1: manual** (operator scripts in `sms-ops`). **Phase 2: automated** via Microsoft Graph (§15). |
| Multi-client model | A client buys one **subscription** that contains **many schools**. Subscription = tenant (isolation and billing boundary); school = scope inside it. Shared database, shared schema; every business table has `subscription_id` and `school_id` (§2.2). |
| Tech stack | Java 21, Spring Boot 4.0.0, Maven, Spring Security OAuth2 Resource Server, Spring Data JPA. |
| Build | Two Maven repos, both published to an Azure Artifacts feed (§5): **`parent-service`** (parent POM: versions, plugins, scans) and **`common-service`** (shared library, itself built on `parent-service`). Services use both. |
| Database | **PostgreSQL** (Azure Database for PostgreSQL – Flexible Server), one database per service, **Flyway** migrations, `ddl-auto: validate`. |
| API gateway | **Azure API Management (APIM)**, Standard v2, private (behind Front Door). |
| Edge and network | **Azure Front Door Premium + WAF** is the only public entry (UI and API on one hostname). Hub-and-spoke VNets, **Azure Firewall** for all egress, private endpoints for every PaaS service, P2S VPN for operators (§10.2). |
| Availability and DR | test and prod are **zone redundant** in the primary region with **pilot-light DR** in a secondary region of the same geography (PostgreSQL cross-region replica, ACR geo-replica, DR Key Vault and network always on; compute rebuilt by Bicep + pipelines). Prod targets RTO 4 h / RPO 15 min; PITR 35 days; long-term immutable backups. Dev has no regional DR (§10.3). |
| Backend hosting | **Azure Kubernetes Service (AKS)**, images in Azure Container Registry. |
| Configuration and secrets | **Azure Key Vault** holds all database settings and every Azure resource setting (Entra issuer / audience, Application Insights, later Service Bus). Services read it directly with **Workload Identity**; only the vault address is plain configuration. One vault per environment (§10.1). |
| Environments | **dev, test, prod**, each in its own spoke VNet with its own AKS, APIM, PostgreSQL, Key Vault and Web App; code is promoted dev → test → prod. **test and prod have the DR setup** (test at smaller size, and it is where failover is rehearsed); dev has none (§10, §10.3). |
| UI | **React** (Vite + TypeScript), login with **MSAL**, hosted on **Azure App Service (Web App)**. Built in the existing `sms-ui-app` repo (replaces the earlier Angular code). |
| CI/CD and security | Azure DevOps pipelines per repo built from shared templates (`sms-pipelines`), federated service connections, security gates (secret scan, SAST, SCA, image / IaC scan, ZAP), same image digest promoted dev → test → prod with approvals; APIM instance, shared config and APIs deployed by separate pipelines (§17). |
| Other databases | None initially. Redis, Cosmos DB / MongoDB (audit logs), AI Search and Blob Storage only for a measured need (§15). |

---

## 1. Goals

1. Every user has exactly one role: `SUPER_ADMIN`, `SUBSCRIPTION_ADMIN`, `ADMIN`, `PRINCIPAL`,
   `TEACHER` or `STUDENT`.
2. Users log in through Entra External ID — with an account we create, or with their own
   organisation's account (federation). The SMS services never see or store passwords.
3. The React UI shows only the menus the user's role allows.
4. Each service enforces the same rules from the token, so hiding a menu is never the only
   protection. A call without the right permission returns `403 Forbidden`.
5. A user can never read or change another subscription's data, and a school-level user only sees
   their own school.
6. One subscription can hold several schools.
7. Everything works with manual user setup first; automation can be added later without changing
   how services authorize requests.

---

## 2. Architecture

```
                 ┌───────────────────────────────┐        ┌───────────────────────────────┐
  Browser ──────▶│ Azure Front Door Premium + WAF │        │ Microsoft Entra External ID   │
  (MSAL login ──▶│ app.<sms-domain> (only public)  │        │ local accounts + federation   │
   goes straight └───────┬────────────────┬───────┘        │ app roles · custom attributes │
   to Entra)  /* (Private │Link)   /sms/* │ Bearer token   └───────────────────────────────┘
                          ▼               │ (Private Link)     ▲ signing keys (JWKS)
         ┌──────────────────────────┐     │                    │
         │ React UI (Azure Web App) │     │                    │
         └──────────────────────────┘     ▼                    │
                                  ┌───────────────────────────────┐  │
                                  │ Azure API Management (private)│─ validate-jwt
                                  │ rate limit · routing          │
                                  └───────┬───────────────┬───────┘
                   /sms/student/**        │               │ /sms/staff/**, /sms/schools
   ┌──────────────────────────────────────┼── AKS (private) ┼─────────────────────────┐
   │                                      ▼               ▼                          │
   │                     ┌────────────────────┐   ┌────────────────────┐              │
   │                     │ student-service     │   │ staff-service       │             │
   │                     │ validates token     │   │ validates token     │             │
   │                     │ common-service      │   │ common-service      │             │
   │                     └─────────┬──────────┘   └─────────┬──────────┘              │
   └───────────────────────────────┼────────────────────────┼─────────────────────────┘
                                   ▼                        ▼
                          PostgreSQL `sms_student`   PostgreSQL `sms_staff`   (private endpoints)
```
Network detail (VNets, subnets, firewall, DNS, VPN): §10.2.

- Each service owns its own database; no shared tables, no cross-database joins. Links between
  services are plain IDs.
- The **user id everywhere is the Entra `oid`** (a UUID), stored as `user_id`.
- Tokens are signed by Entra (RS256). Services and APIM verify them with Entra's public keys; no
  shared secret exists anywhere.
- Only Azure Front Door is public. APIM, the Web App, AKS, PostgreSQL and Key Vault are private
  (Private Link / private endpoints); all outbound traffic leaves through Azure Firewall (§10.2).
- Database and Azure resource settings come from **Azure Key Vault**, read by each service with its
  own managed identity (§10.1). No credentials exist in repos, images, Helm values or pipelines.

### 2.1 Repositories (Azure DevOps project `sms-001`)

| Repo | Contents |
|------|----------|
| `parent-service` | Parent POM only (`com.sms:parent-service`, packaging `pom`): dependency versions, plugins, scans (§5). Published to the Azure Artifacts feed `sms-maven`. |
| `common-service` | Shared **library** (`com.sms:common-service`, a jar, not a running service): token validation, permissions, tenancy, error format (§5). Inherits from `parent-service`. Published to `sms-maven`. |
| `student-service` | Spring Boot service, Dockerfile, Helm chart, pipeline. |
| `staff-service` | Spring Boot service, Dockerfile, Helm chart, pipeline. |
| `sms-ui-app` | React app (replaces the earlier Angular code in this repo), pipeline to the Web App. |
| `sms-ops` | Entra setup scripts, tenant registry, infrastructure as code (Bicep, including Key Vault, role assignments and federated credentials), APIM definitions. |
| `sms-pipelines` | Shared Azure DevOps YAML templates (stages, jobs, security gates), released by tag (§17). |
| `auth-service` | Not used in phase 1. Becomes `organization-service` in phase 2, or is deleted (§15). |

The service template `sms-cookie-cutter` (GitHub `SMS-001/cookie-cutter`) is updated to inherit
from `parent-service`, so new services start on the right base.

### 2.2 Multi-tenancy (subscription = tenant, school = scope)

```
Platform  (SUPER_ADMIN)
└── Subscription "Greenwood Group"                                   ← tenant  (sms_subscription)
    ├── SUBSCRIPTION_ADMIN users      (work across all schools below)
    ├── School "Greenwood North"                                     ← scope   (sms_school)
    │   └── ADMIN, PRINCIPAL, TEACHER, STUDENT users
    └── School "Greenwood South"
        └── ADMIN, PRINCIPAL, TEACHER, STUDENT users
```

| Aspect | Rule |
|--------|------|
| Tenant | The **subscription**. No query, list or report ever crosses it. |
| Scope | The **school**. School-level users belong to one school; `SUBSCRIPTION_ADMIN` has no school and works on all schools of its subscription. |
| Model | Shared schema; every business table has `subscription_id UUID NOT NULL` and `school_id UUID NOT NULL`. |
| Tenant source | The `sms_subscription` claim. Never a request body or header. |
| School source | School-level user: always the `sms_school` claim. Subscription-wide user: optional `X-School-Id` header to pick one school; no header = all schools of the subscription (lists only). |
| Enforcement | Entities carry `@TenantId private UUID subscriptionId;` resolved from the token, so Hibernate filters and stamps every query. A `SchoolScope` bean gives the effective school and repositories filter by `schoolId`. |
| Uniqueness | Within a subscription: `UNIQUE (subscription_id, email)`, `UNIQUE (subscription_id, user_id)`. |
| Extra safety (optional) | PostgreSQL row-level security with `SET app.subscription_id` per connection. |
| Moving a big client out | Because `subscription_id` is everywhere, one subscription can later be exported into its own database. |

---

## 3. Identity and access (Entra External ID)

### 3.1 Entra setup (phase 1)

| Item | Setting |
|------|---------|
| Tenant | One **external tenant** per environment: `sms-users-dev`, `sms-users-test`, `sms-users` (prod). Test has its own tenant so app roles, attributes, user flows and federation are rehearsed there exactly as in prod. |
| App registration | One registration **`sms-app`** used by both the SPA and the APIs: SPA platform with redirect URIs (`http://localhost:5173`, `https://<webapp>.azurewebsites.net`); *Expose an API* with Application ID URI `api://sms-app` and scope `access`; access token version 2. One registration means roles and attributes appear in both the ID token (read by the UI) and the access token (read by the services). |
| App roles | `SUPER_ADMIN`, `SUBSCRIPTION_ADMIN`, `ADMIN`, `PRINCIPAL`, `TEACHER`, `STUDENT` (member type: users / groups). |
| Custom user attributes | `sms_subscription` (UUID string), `sms_school` (UUID string, empty for `SUBSCRIPTION_ADMIN` / `SUPER_ADMIN`). Added to ID and access token claims. |
| Assignment required | **Yes** on the enterprise application: a user without an app role cannot get a token, so self-sign-ups and unknown federated users have no access. |
| User flow | Sign-in with email + password and/or email one-time code. Self-service password reset on. |
| Federation (per client) | Add the client's Entra ID / Google / OIDC / SAML identity provider and its email domains to the user flow. |

Entra may emit custom attributes with a generated name (e.g. `extension_<appId>_sms_subscription`).
Claim names are therefore **configuration** in `common-service` (`sms.security.claims.*`), not hard-coded.

### 3.2 Token claims used by SMS

| Claim | Example | Used for |
|-------|---------|----------|
| `oid` | `3f2b8c1e-…` | user id (`user_id` in every service) |
| `email` | `anita@greenwood.edu` | display; linking a profile on first login (§4.2) |
| `name` | `Anita Sharma` | display |
| `roles` | `["TEACHER"]` | user type → permissions |
| `sms_subscription` | `c7e94d2a-…` | tenant (`@TenantId`) |
| `sms_school` | `b1d4a7f0-…` | school scope (absent for subscription-wide users) |
| `aud` / `iss` / `exp` | `api://sms-app` / External ID issuer / +1 h | validated by APIM and services |

Tokens without `roles` or `sms_subscription` (except `SUPER_ADMIN`) get `403` with a clear message.
A school-level role without `sms_school` also gets `403`.

### 3.3 Permissions and role → permission matrix

Code checks **permissions**, not role names. The role → permission mapping is a fixed table in
`common-service` (`RolePermissions`) and mirrored in the UI (`permissions.ts`); a test keeps the two in sync.

| Permission | Meaning |
|------------|---------|
| `REGISTER_ADMIN`, `REGISTER_PRINCIPAL`, `REGISTER_TEACHER` | Create a staff profile with that role |
| `REGISTER_STUDENT` | Create a student profile |
| `VIEW_STAFF` | Search / list staff |
| `VIEW_STUDENTS` | Search / list students |
| `VIEW_OWN_PROFILE` | See own profile |
| `MANAGE_SUBSCRIPTIONS`, `MANAGE_SCHOOLS`, `REGISTER_SUBSCRIPTION_ADMIN` | Phase 2 (organization-service) |

| Permission | SUPER_ADMIN | SUBSCRIPTION_ADMIN | ADMIN | PRINCIPAL | TEACHER | STUDENT |
|------------|:-----------:|:------------------:|:-----:|:---------:|:-------:|:-------:|
| `REGISTER_ADMIN`     |  | ✅ | ✅ |    |    |    |
| `REGISTER_PRINCIPAL` |  |    | ✅ |    |    |    |
| `REGISTER_TEACHER`   |  |    | ✅ | ✅ |    |    |
| `REGISTER_STUDENT`   |  |    | ✅ | ✅ |    |    |
| `VIEW_STAFF`         |  | ✅ | ✅ | ✅ |    |    |
| `VIEW_STUDENTS`      |  | ✅ | ✅ | ✅ | ✅ |    |
| `VIEW_OWN_PROFILE`   | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |

`SUPER_ADMIN` is the platform operator. In phase 1 it does its work through `sms-ops` scripts and
has no school data access in the app.

### 3.4 Role → menu matrix (React UI)

Columns: SUB = `SUBSCRIPTION_ADMIN`.

| Menu item | Route | Required permission | SUB | ADMIN | PRINCIPAL | TEACHER | STUDENT |
|-----------|-------|---------------------|:---:|:-----:|:---------:|:-------:|:-------:|
| Home | `/` | logged in | ✅ | ✅ | ✅ | ✅ | ✅ |
| School switcher (NavBar) | — | subscription-wide user | ✅ | | | | |
| Registration → Student Registration | `/student/registration` | `REGISTER_STUDENT` | | ✅ | ✅ | | |
| Registration → Staff Registration | `/staff/registration` | any `REGISTER_ADMIN/PRINCIPAL/TEACHER` | ✅ | ✅ | ✅ | | |
| Show Details → Show Students | `/student/display` | `VIEW_STUDENTS` | ✅ | ✅ | ✅ | ✅ | |
| Show Details → Show Staff | `/staff/display` | `VIEW_STAFF` | ✅ | ✅ | ✅ | | |
| My Profile | `/profile` | `VIEW_OWN_PROFILE` | ✅ | ✅ | ✅ | ✅ | ✅ |
| Contact Us | `/contact` | public | ✅ | ✅ | ✅ | ✅ | ✅ |
| Sign in / Sign out | — | public / logged in | ✅ | ✅ | ✅ | ✅ | ✅ |

On **Staff Registration** the role dropdown lists only roles the user may create
(principal → `TEACHER`; admin → `TEACHER`, `PRINCIPAL`, `ADMIN`; subscription admin → `ADMIN`, with a
school selector).

### 3.5 How a service authorizes a request

`common-service` auto-configures this in every service:

```java
@Bean
Converter<Jwt, AbstractAuthenticationToken> smsJwtAuthenticationConverter(SmsClaimsProperties claims) {
    return jwt -> {
        List<String> roles = jwt.getClaimAsStringList(claims.getRoles());
        List<GrantedAuthority> authorities = new ArrayList<>(RolePermissions.forRoles(roles)); // VIEW_STUDENTS, ...
        if (roles != null) {
            roles.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
        }
        return new JwtAuthenticationToken(jwt, authorities, jwt.getClaimAsString(claims.getUserId()));
    };
}
```

```yaml
spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: ${SMS_ENTRA_ISSUER}        # https://<tenant>.ciamlogin.com/<tenant-id>/v2.0
          audiences: ${SMS_ENTRA_AUDIENCE:api://sms-app}
sms:
  security:
    claims:
      subscription: ${SMS_CLAIM_SUBSCRIPTION:sms_subscription}
      school: ${SMS_CLAIM_SCHOOL:sms_school}
```

The `${SMS_ENTRA_*}` environment variables are the **local** values. With the `azure` profile
(AKS), `issuer-uri` and `audiences` come from the Key Vault secrets `entra-issuer` and
`entra-audience` instead (§10.1).

```java
@PreAuthorize("hasAuthority('VIEW_STUDENTS')")
@PostMapping("/sms/student/search")
public Page<StudentResponse> search(@RequestBody @Valid SearchStudentRequest request) { … }
```

`SmsPrincipal` (from `common-service`) gives controllers `userId` (oid), `email`, `role`,
`subscriptionId` and `schoolId` without parsing claims by hand.

---

## 4. Flows

### 4.1 Sign-in

```
React ── MSAL loginRedirect(scopes: api://sms-app/access) ──▶ Entra External ID
         (federated client: domain_hint → client's own login page)
      ◀── ID token + access token {oid, email, roles, sms_subscription, sms_school}
AuthContext: role from idTokenClaims.roles → permissions → menu
every API call: acquireTokenSilent → Authorization: Bearer <access token> ──▶ APIM ──▶ service
      ◀── 200 | 401 (invalid / expired token → MSAL re-login) | 403 (not allowed)
```

### 4.2 Registering a student or staff member (phase 1)

```
1. ADMIN / PRINCIPAL in the UI ── POST /sms/student/profile {email, firstName, lastName, ...}
   student-service checks REGISTER_STUDENT; subscription + school from the token
   ──▶ 201, profile status PENDING_LOGIN, user_id empty
2. Operator (phase 1, manual) runs sms-ops script for pending users:
   creates the Entra account, assigns app role STUDENT, sets sms_subscription + sms_school
   (the school admin exports pending users as CSV from the list page)
3. Student signs in for the first time ── GET /sms/student/me
   no profile with user_id = oid → find profile with same subscription + email and empty user_id
   → set user_id = oid, status ACTIVE (linking)
```

Staff use the same flow on `staff-service` (`/sms/staff/profile`, `/sms/staff/me`).
Linking uses the token's `email`, which is trusted because the account and its attributes were
created by the operator (local accounts) or come from an identity provider configured by us.

### 4.3 Onboarding a subscription with several schools (phase 1)

```
1. Operator  sms-ops: new-subscription  → UUID + entry in tenants/registry.yaml
             sms-ops: new-school (×n)   → UUIDs, registry entry, row in staff-service `schools`
2. Operator  creates the SUBSCRIPTION_ADMIN account: app role, sms_subscription (no school)
3. SUBSCRIPTION_ADMIN signs in, picks a school in the switcher, creates the school's ADMIN
   staff profile (POST /sms/staff/profile with X-School-Id)
4. Operator  creates the ADMIN accounts (step 2 of §4.2)
5. Each ADMIN signs in, is linked, and registers principals, teachers and students (§4.2)
```

Federated clients: a federated user's Entra object is created at their first sign-in. In phase 1
they sign in once (no access yet), the operator assigns role and attributes, and they sign in again.

---

## 5. Build: `parent-service` and `common-service`

Two separate repos, built and released independently, both published to the Azure Artifacts feed
`sms-maven`:

```
parent-service   com.sms:parent-service   (packaging pom)   ← inherits spring-boot-starter-parent 4.0.0
common-service   com.sms:common-service   (jar)             ← parent: parent-service
student-service  com.sms:student-service  (jar)             ← parent: parent-service, depends on common-service
staff-service    com.sms:staff-service    (jar)             ← parent: parent-service, depends on common-service
```

Release order: `parent-service` → `common-service` → services. A change to the parent (for example a
CVE override) is released first, then `common-service` is rebuilt on it, then each service.

`parent-service` (inherits `spring-boot-starter-parent` 4.0.0):

| Section | Contents |
|---------|----------|
| `<properties>` | `java.version` 21; versions of springdoc, Testcontainers, `common-service`; overrides of transitive libraries when a CVE fix is needed. |
| `<dependencyManagement>` | `common-service`, springdoc, Testcontainers BOM, **Spring Cloud Azure BOM** (Key Vault starter, §10.1). Services declare these without versions. |
| `<pluginManagement>` / `<build>` | `maven-enforcer-plugin` (Java 21, Maven 3.9, no duplicate dependency versions), Failsafe (runs the `*IT` integration tests; Surefire runs `*Test`), JaCoCo. Profile `scan`: OWASP `dependency-check-maven`, fails at CVSS 7 (CI runs `mvn verify -Pscan`, so normal builds do not download the vulnerability database). Lombok is not used. |
| `<distributionManagement>` | Azure Artifacts feed `sms-maven`. |

`common-service` — infrastructure only, no business logic or entities:

| Class | Purpose |
|-------|---------|
| `security/SmsSecurityAutoConfiguration` | Resource-server filter chain (health, API docs and `/error` are open, everything else needs a token), token converter (§3.5), `@EnableMethodSecurity`. The audience check is the standard `spring.security.oauth2.resourceserver.jwt.audiences` property. Registered before Boot's own security auto-configuration. |
| `security/Role`, `Permission`, `RolePermissions` | Roles, permissions, fixed mapping (§3.3). |
| `security/SmsPrincipal`, `SmsPrincipalProvider`, `SmsPrincipalArgumentResolver` | Typed access to `oid`, email, role, subscription, school; a controller method can declare a `SmsPrincipal` parameter. |
| `security/SmsClaimsFilter` | Rejects a valid token that lacks the SMS role / subscription / school with a 403 and a clear message, before any controller runs. |
| `security/SmsClaimsProperties` | Configurable claim names (`sms.security.claims.*`). |
| `tenancy/SubscriptionTenantResolver`, `SmsTenancyAutoConfiguration` | Hibernate `CurrentTenantIdentifierResolver<UUID>` from `sms_subscription`; with no usable token it returns an all-zero id that matches no rows. Active only in services that use JPA. |
| `tenancy/SchoolScope` | Effective school: `sms_school`, or `X-School-Id` for subscription-wide users (empty = all schools). Does not know the school list: the service that owns it validates the header (`staff-service` does). |
| `web/ApiErrorHandler`, `ApiError`, `ApiException`, `PageResponse` | Common error format, 400 / 403 / 409, and the page envelope of search results. |

Services use:

```xml
<parent>
  <groupId>com.sms</groupId>
  <artifactId>parent-service</artifactId>
  <version>1.0.0</version>
  <relativePath/>
</parent>
<dependencies>
  <dependency><groupId>com.sms</groupId><artifactId>common-service</artifactId></dependency>
  <dependency><groupId>com.azure.spring</groupId><artifactId>spring-cloud-azure-starter-keyvault-secrets</artifactId></dependency>
  …
</dependencies>
```

**Vulnerability fixes:** bump Spring Boot or a library version in `parent-service` → release a new
version → Renovate opens a "bump parent-service" pull request in `common-service` and in each
service repo → `common-service` is released on the new parent and services pick up both → each
service's pipeline rebuilds, scans and deploys independently. Container images are also scanned by
Microsoft Defender for Cloud in ACR.

---

## 6. `student-service`

| Item | Value |
|------|-------|
| Package | `com.sms.student` |
| Local port | 8082 (8080 inside the container) |
| Database | PostgreSQL `sms_student` |

Table `student_profiles`:

| Column | Type | Notes |
|--------|------|-------|
| `id` | UUID | primary key |
| `subscription_id` | UUID | tenant (`@TenantId`) |
| `school_id` | UUID | school scope |
| `user_id` | UUID | Entra `oid`; empty until first sign-in links it |
| `email` | varchar(200) | linking key; `UNIQUE (subscription_id, email)` |
| `first_name`, `last_name` | varchar | copy for lists (Entra stays the login source) |
| `date_of_birth` | date | replaces `age` |
| `status` | varchar(20) | `PENDING_LOGIN` / `ACTIVE` / `INACTIVE` |
| `created_by`, `created_at` | UUID, timestamptz | auditing |

Endpoints (through APIM):

| Method | Path | Permission | Notes |
|--------|------|------------|-------|
| POST | `/sms/student/profile` | `REGISTER_STUDENT` | creates a `PENDING_LOGIN` profile in the caller's school |
| POST | `/sms/student/search` | `VIEW_STUDENTS` | `{pageNo, pageSize, name?, status?}`; subscription-wide users see all schools unless `X-School-Id` is sent |
| GET | `/sms/student/me` | `VIEW_OWN_PROFILE` | links on first call (§4.2) |
| GET | `/actuator/health/**` | — | Kubernetes probes only; not published in APIM |
| GET | `/v3/api-docs` | — | OpenAPI document that the pipeline imports into APIM |

Created profiles have status `PENDING_LOGIN`; `me` sets `user_id` and `ACTIVE`. Linking only matches a
profile of the same subscription **and** the same school as the token, so an email cannot link across
schools.

**Phase-1 limitation:** the list of schools lives in `staff-service`, so `student-service` cannot check
that an `X-School-Id` header (subscription admins) names a school of the subscription. Rows are still
isolated by subscription, so nothing can leak across tenants; a wrongly typed school id would only
create a row in a school that does not exist. Subscription admins have no `REGISTER_STUDENT`
permission anyway, so today the header only filters search results. `organization-service` (phase 2)
closes this.

---

## 7. `staff-service`

| Item | Value |
|------|-------|
| Package | `com.sms.staff` |
| Local port | 8083 (8080 inside the container) |
| Database | PostgreSQL `sms_staff` |

Table `staff_profiles`: same columns as `student_profiles`, plus `role` (`ADMIN` / `PRINCIPAL` /
`TEACHER`, copy for lists), `designation` (e.g. subject) and `joining_date` instead of `date_of_birth`.

Table `schools` (**phase 1 reference data**, moves to `organization-service` in phase 2):
`id` UUID, `subscription_id` (`@TenantId`), `code` (unique per subscription), `name`, `active`.
Rows are inserted by the operator (`sms-ops` new-school script); there is no create API in phase 1.

Endpoints (through APIM):

| Method | Path | Permission | Notes |
|--------|------|------------|-------|
| POST | `/sms/staff/profile` | `REGISTER_<role in body>` | school from token; subscription-wide users send `X-School-Id`, which must be one of their subscription's schools |
| POST | `/sms/staff/search` | `VIEW_STAFF` | `{pageNo, pageSize, role?, status?}` |
| GET | `/sms/staff/me` | `VIEW_OWN_PROFILE` | links on first call |
| GET | `/sms/schools` | logged in | active schools of the caller's subscription (feeds the school switcher) |
| GET | `/actuator/health/**` | — | Kubernetes probes only |
| GET | `/v3/api-docs` | — | OpenAPI document that the pipeline imports into APIM |

A school named in `X-School-Id` must be an active school of the caller's subscription (Hibernate's
tenant filter hides other subscriptions' schools), otherwise `403`. School-level users never need the
check: their school comes from the token. `SUBSCRIPTION_ADMIN` has no staff profile, so its `/me` is `404`.

---

## 8. Azure API Management

| Concern | Setting |
|---------|---------|
| APIs | `student-api` → `/sms/student/*`; `staff-api` → `/sms/staff/*`, `/sms/schools`. Backends are the services' internal AKS addresses. |
| Token check | `validate-jwt` policy with the External ID OpenID configuration, audience `api://sms-app`, required claim `roles`. Bad tokens → `401` before reaching AKS. |
| CORS | Not needed in Azure: Front Door serves UI and API from the same origin. Keep a CORS policy only if APIM is called from another origin (e.g. a dev UI on `http://localhost:5173` against the dev APIM). |
| Hardening | Rate limit per user (`oid`) or client IP (from `X-Forwarded-For` / `X-Azure-ClientIP`, since all traffic comes through Front Door); reject requests without our `X-Azure-FDID`; strip inbound `X-Tenant-*` style headers; pass `X-School-Id`. |
| Network | Standard v2: inbound private endpoint (Front Door Private Link), outbound VNet integration reaching the AKS internal ingress over HTTPS; public access off (§10.2). Services also validate the token; APIM is not the only check. |
| Definitions | OpenAPI documents from each service (springdoc), imported by the pipeline; policies kept in `sms-ops`. Instance, shared config and API import are three separate pipeline pieces (§17.7). |

---

## 9. React UI (`sms-ui-app`)

### 9.1 Stack

| Item | Choice |
|------|--------|
| Build | Vite + React 18 + TypeScript |
| Login | `@azure/msal-browser` + `@azure/msal-react` (auth code + PKCE) |
| Routing | `react-router-dom` v7 (v6 has open `npm audit` advisories) |
| HTTP | `axios`; interceptor adds `Authorization` (from `acquireTokenSilent`) and `X-School-Id` |
| Styling | Bootstrap 5 |
| Tests | Vitest + React Testing Library |
| Hosting | Azure App Service (Linux, Node), static build served as a single-page app |

### 9.2 Structure

```
sms-ui-app/
├── public/config.json           runtime config: Entra client id, authority, API base URL, scopes, claim names
└── src/
    ├── main.tsx / App.tsx       loads config, MsalProvider, routes
    ├── config.ts, menu.ts       config loader; the role-to-menu table of section 3.4
    ├── exportPending.ts         "Export pending" CSV for the operator scripts
    ├── auth/
    │   ├── msal.ts              MSAL instance (code flow with PKCE, session storage)
    │   ├── AuthContext.tsx      user, role, subscriptionId, schoolId, hasPermission(), signOut()
    │   ├── schoolStore.ts       school chosen in the switcher (read by the axios interceptor)
    │   ├── RequireAuth.tsx      not signed in → MSAL loginRedirect; no role → NoAccessPage
    │   ├── RequirePermission.tsx any-of permissions, else "Not allowed"
    │   └── permissions.ts       role → permission mapping (mirrors common-service)
    ├── api/
    │   ├── http.ts              axios instance: Bearer token, X-School-Id, error mapping
    │   ├── studentApi.ts, staffApi.ts, useSchools.ts, types.ts
    ├── components/
    │   ├── NavBar.tsx           role-aware menu, user + role badge, Sign out
    │   ├── SchoolSwitcher.tsx   subscription-wide users: "All schools" or one school
    │   └── FormError.tsx, Pager.tsx
    ├── pages/
    │   ├── HomePage, ContactPage, ProfilePage, NoAccessPage (signed in but no role yet)
    │   ├── student/StudentRegistrationPage, StudentListPage (status + "Export pending" CSV)
    │   └── staff/StaffRegistrationPage, StaffListPage
    └── test/                    Vitest: role matrix, menu per role, route guard, NavBar, CSV
```

`config.json` is read at start-up, so one build is promoted from dev to prod and only the Web App
configuration differs.

### 9.3 Routes

```tsx
<Routes>
  <Route path="/contact" element={<ContactPage />} />
  <Route element={<RequireAuth />}>
    <Route path="/" element={<HomePage />} />
    <Route path="/profile" element={<ProfilePage />} />
    <Route element={<RequirePermission any={[P.REGISTER_STUDENT]} />}>
      <Route path="/student/registration" element={<StudentRegistrationPage />} />
    </Route>
    <Route element={<RequirePermission any={[P.VIEW_STUDENTS]} />}>
      <Route path="/student/display" element={<StudentListPage />} />
    </Route>
    <Route element={<RequirePermission any={STAFF_REGISTRATION} />}>
      <Route path="/staff/registration" element={<StaffRegistrationPage />} />
    </Route>
    <Route element={<RequirePermission any={[P.VIEW_STAFF]} />}>
      <Route path="/staff/display" element={<StaffListPage />} />
    </Route>
  </Route>
  <Route path="*" element={<Navigate to="/" />} />
</Routes>
```

`STAFF_REGISTRATION` = `[P.REGISTER_ADMIN, P.REGISTER_PRINCIPAL, P.REGISTER_TEACHER]`.
The UI never decides permissions on its own; hiding menus is for usability — the services' checks
are the real security.

---

## 10. Deployment on Azure

**Environments:**

| | dev | test | prod |
|---|-----|------|------|
| Purpose | Daily integration, developers | Release testing (QA, UAT), performance tests, **DR and restore rehearsals** | Live clients |
| Deployed by | Every merge to `main` | A release candidate promoted from dev (same image tag) | The same tag, promoted from test after approval |
| Spoke VNet / DR spoke | `10.30.0.0/16` / none | `10.40.0.0/16` / `10.41.0.0/16` | `10.20.0.0/16` / `10.21.0.0/16` |
| Key Vault / DR vault | `kv-sms-dev` / — | `kv-sms-test` / `kv-sms-test-dr` | `kv-sms-prod` / `kv-sms-prod-dr` |
| Front Door | `dev.<sms-domain>` (profile `afd-sms-nonprod`) | `test.<sms-domain>` (`afd-sms-nonprod`) | `app.<sms-domain>` (profile `afd-sms-prod`) |
| Entra External ID tenant | `sms-users-dev` | `sms-users-test` | `sms-users` |
| Zone redundancy | No (single zone, smallest SKUs) | Yes, same topology as prod at smaller sizes | Yes |
| Regional DR | None | Pilot light, like prod | Pilot light |
| Data | Synthetic | Synthetic or **anonymised** copies of prod; never real student data | Real |
| Who has access | Developers (read Key Vault, DB via VPN) | QA / ops; developers read-only | Ops only, changes by pipeline |

Each environment has its own AKS cluster (namespace `sms`), APIM, PostgreSQL server, Web App and Key Vault,
created from the same Bicep with an environment parameter, so test is a faithful rehearsal of prod.


| Need | Azure service | Notes |
|------|---------------|-------|
| Backend | **AKS** | One private cluster per environment (dev, test, prod), namespace `sms`. One Helm chart per service (in its repo). Services are `ClusterIP` behind an internal ingress; only APIM reaches it. |
| Images | **Azure Container Registry** | Attached to AKS; images scanned by Defender for Cloud. |
| Edge | **Front Door Premium + WAF** | Only public endpoint; `/sms/*` → APIM, `/*` → Web App, both over Private Link (§10.2). |
| Gateway | **API Management** | §8. |
| UI | **App Service (Web App)** | Private endpoint only, served through Front Door. Linux, Node runtime; deploys the `dist/` build; start command serves it as a SPA (e.g. `pm2 serve /home/site/wwwroot --no-daemon --spa`). |
| Identity | **Entra External ID** | §3.1. |
| Database | **PostgreSQL Flexible Server** | Private (VNet) access; databases `sms_student`, `sms_staff`. Connection settings and credentials are Key Vault secrets (§10.1). |
| Configuration and secrets | **Key Vault** | One vault per environment; services read it directly through **Workload Identity** with the Spring Cloud Azure Key Vault property source. See §10.1. |
| Scaling / health | HPA, Actuator liveness / readiness probes | |
| Monitoring | Container Insights, Application Insights (Java agent), Log Analytics | |
| CI/CD | Azure DevOps Pipelines per repo | build → test → OWASP scan → image → ACR → Helm deploy to AKS; UI → Web App; OpenAPI → APIM. Details and security gates: §17. |
| Network | **VNets, Azure Firewall, private endpoints, VPN Gateway** | Hub-and-spoke, see §10.2. |
| Infrastructure as code | Bicep in `sms-ops` | Network (hub, spokes, firewall policy, route tables, NSGs, private DNS, VPN), Front Door + WAF, AKS, ACR, APIM, PostgreSQL, Key Vault (with role assignments and workload identity federation), Web App. |

### 10.1 Configuration and secrets (Azure Key Vault)

Rule: **all database settings and every Azure resource setting live in Azure Key Vault** (not in
code, images, Helm values or pipeline variables). Only the vault address is plain configuration.

| Item | Setting |
|------|---------|
| Vaults | One per environment: `kv-sms-dev`, `kv-sms-test`, `kv-sms-prod`, plus the DR vaults `kv-sms-test-dr`, `kv-sms-prod-dr` (§10.3). Soft-delete and purge protection on; public network access off, private endpoint in the AKS VNet; diagnostic logs to Log Analytics. |
| Access model | Azure **RBAC** (not access policies). Each service has its own user-assigned managed identity, bound to its Kubernetes service account with **Workload Identity**, and holds only **Key Vault Secrets User**. Service-specific secrets (`student-db-*`, `staff-db-*`) are assigned at secret level to that service's identity; shared secrets (`entra-*`, `appinsights-*`) to all service identities. Only the pipeline identity and operators can write. |
| How services read it | Spring Cloud Azure Key Vault property source (`spring-cloud-azure-starter-keyvault-secrets`) with `DefaultAzureCredential`: Workload Identity in AKS, `az login` on a developer machine. Enabled by the `azure` Spring profile; secrets are read at start-up and are **not** copied into Kubernetes Secrets or environment variables. |
| Plain (non-secret) configuration | Helm / ConfigMap: `SPRING_PROFILES_ACTIVE=azure`, `AZURE_KEYVAULT_ENDPOINT` (e.g. `https://kv-sms-prod.vault.azure.net/`). `AZURE_CLIENT_ID` is injected by the Workload Identity webhook. Behaviour settings that are not secret (claim names, log levels, page sizes) stay in `application.yml`. |
| Naming | Kebab-case (Key Vault allows letters, digits and hyphens only): `<service>-db-url`, `entra-issuer`, … |
| Populating | Bicep creates the vault, role assignments and federated credentials, and writes generated values (the PostgreSQL admin password, connection strings of resources it creates) straight into the vault, so nobody handles them. The remaining values (Entra issuer, audience) are set once by the operator. Never in a repo. |
| Rotation | New secret version in the vault, then a rolling restart of the affected service (values are read at start-up). Automate with a Key Vault rotation policy later. |

Secrets and settings in the vault:

| Secret | Read by | Content |
|--------|---------|---------|
| `student-db-url`, `student-db-username`, `student-db-password` | `student-service` | JDBC URL of `sms_student` on the Flexible Server, database user, password |
| `staff-db-url`, `staff-db-username`, `staff-db-password` | `staff-service` | the same for `sms_staff` |
| `entra-issuer`, `entra-audience` | all services | External ID issuer URI and audience `api://sms-app` |
| `appinsights-connection-string` | all services | Application Insights connection string |
| `servicebus-namespace` (phase 2) | services that publish / consume events | namespace address only; access is by RBAC (Service Bus Data Sender / Receiver), no key |

Each service maps them in `application-azure.yml` (template in the cookie-cutter); the default
`application.yml` keeps the local values:

```yaml
# application.yml (local: environment variables with harmless defaults)
spring:
  datasource:
    url: ${DB_URL:jdbc:postgresql://localhost:5432/sms_student}
    username: ${DB_USER:sms}
    password: ${DB_PASSWORD:sms}

# application-azure.yml (AKS: values come from Key Vault)
spring:
  cloud.azure.keyvault.secret.property-sources:
    - name: sms-kv
      endpoint: ${AZURE_KEYVAULT_ENDPOINT}
  datasource:
    url: ${student-db-url}
    username: ${student-db-username}
    password: ${student-db-password}
  security.oauth2.resourceserver.jwt:
    issuer-uri: ${entra-issuer}
    audiences: ${entra-audience}
```

Other consumers of Key Vault:

| Consumer | How |
|----------|-----|
| Web App (UI) | Only public values (Entra client id, authority, API URL) in `config.json`; a browser app cannot hold secrets. An App Setting that needs a secret uses a Key Vault reference through the Web App's managed identity. |
| APIM | Named values backed by Key Vault through the APIM managed identity. |
| Azure DevOps pipelines | A variable group linked to Key Vault through a service connection that uses workload identity federation; no secret is stored in Azure DevOps. |
| Phase 2 Graph calls | Managed identity with Graph application permissions; no client secret. |

**Local development:** two options. (1) The default profile with a local PostgreSQL (each service has
a `docker-compose.yml`: `student-service` on `localhost:5434`, `staff-service` on `localhost:5435`, both
chosen to stay clear of a native PostgreSQL on 5432) and environment-variable defaults; no Azure access
needed. (2) The `azure` profile after `az login` against `kv-sms-dev`, which developers can read. Tests
never use Key Vault.

**Local run ports and proxy:** services run on 8082 / 8083 and the **dev** External ID tenant is
used for login. The Vite dev server proxies `/sms/student` → 8082 and `/sms/staff`,
`/sms/schools` → 8083 (no APIM locally).

### 10.2 Networking (VNet, subnets, firewall, Front Door)

![Network architecture](images/network-architecture.png)

Diagram source: `images/network-architecture.svg` (re-render the PNG with headless Chrome after editing).

Principles:

1. **Azure Front Door Premium is the only public entry point.** It serves the UI and the API under one
   hostname: `/sms/*` → APIM, everything else → Web App. Same origin means **no CORS in Azure**, and
   the UI's empty `apiBaseUrl` in `config.json` already works.
2. **Every origin and data service is private.** Web App, APIM, AKS ingress, PostgreSQL, Key Vault
   and ACR have public network access **off**; Front Door reaches its origins over **Private Link**.
3. **Hub-and-spoke.** One hub VNet (firewall, VPN, DNS, build agents) shared by the `dev`, `test` and
   `prod` spokes. Spokes talk to each other only through the firewall, and the firewall denies all
   traffic between environments.
4. **All egress goes through Azure Firewall** (UDR `0.0.0.0/0`), with an FQDN allow-list. Nothing in a
   spoke has a public IP.

```
                Internet (browsers)                        Microsoft Entra External ID
                       │ HTTPS  app.<sms-domain>            (*.ciamlogin.com; browser signs in directly)
                       ▼
        ┌──────────────────────────────────┐
        │ Azure Front Door Premium + WAF    │  managed TLS cert · DRS + bot rules · rate limit
        │  /sms/*  → APIM   /*  → Web App    │
        └───────┬───────────────────┬───────┘
     Private Link│                   │Private Link
┌────────────────┼───────────────────┼──────────── vnet-sms-prod  10.20.0.0/16 ───────────────┐
│ snet-private-endpoints ▼                   ▼                                                   │
│   [PE APIM] [PE Web App] [PE PostgreSQL] [PE Key Vault] [PE ACR]                               │
│        │                     ▲              ▲                                                │
│ snet-apim (outbound)          │              │                                                │
│   APIM Standard v2 ──HTTPS──▶ snet-aks-ingress: internal LB 10.20.4.10 (App Routing NGINX)   │
│                                    │                                                         │
│ snet-aks-nodes  ┌──────────────────▼────────────────────┐   pods: CNI Overlay 192.168.0.0/16  │
│   private AKS   │ student-service   staff-service        │──▶ PE PostgreSQL / PE Key Vault     │
│                 └───────────────────────────────────────┘                                   │
│        UDR 0.0.0.0/0 ─────────────────────────────┐                                        │
└───────────────────────────────────────────────────┼────────────────────────────────────────┘
                                         VNet peering│                     (dev 10.30/16, test 10.40/16:
┌───────────────────────────── vnet-sms-hub  10.10.0.0/22 ───────────────┐  same layout, own Front
│  Azure Firewall (DNS proxy, FQDN allow-list) ──▶ Internet (SNAT, 1 PIP)  │  Door endpoint/route)
│  VPN Gateway (P2S, Entra auth)   DNS Private Resolver (inbound)          │
│  Managed DevOps Pool agents (pipelines → private AKS, ACR, Key Vault)    │
│  Private DNS zones (privatelink.*) linked to hub + spokes                │
└──────────────────────────────────────────────────────────────────────┘
```

**Address plan** (no overlap with each other, the P2S pool or the AKS overlay ranges, so on-premises or
partner networks can be connected later):

| VNet / range | CIDR | Subnets |
|--------------|------|---------|
| `vnet-sms-hub` | `10.10.0.0/22` | `AzureFirewallSubnet` `10.10.0.0/26` · `AzureFirewallManagementSubnet` `10.10.0.64/26` (only if a Basic firewall is used) · `GatewaySubnet` `10.10.0.128/27` · `snet-dns-inbound` `10.10.0.160/28` (delegated to `Microsoft.Network/dnsResolvers`) · `AzureBastionSubnet` `10.10.1.0/26` (reserved, not deployed) · `snet-build` `10.10.2.0/24` (delegated to `Microsoft.DevOpsInfrastructure/pools`) |
| `vnet-sms-prod` | `10.20.0.0/16` | `snet-aks-nodes` `10.20.0.0/22` · `snet-aks-ingress` `10.20.4.0/24` · `snet-apim` `10.20.6.0/27` (APIM v2 outbound, delegated to `Microsoft.Web/serverFarms`) · `snet-private-endpoints` `10.20.7.0/24` · free `10.20.8.0/21` for later (Service Bus PE, App Gateway for Containers, a second node pool) |
| `vnet-sms-test` | `10.40.0.0/16` | same layout as prod with `10.40.x.x` |
| `vnet-sms-dev` | `10.30.0.0/16` | same layout as prod with `10.30.x.x` |
| DR region (§10.3) | `vnet-sms-hub-dr` `10.11.0.0/22`, `vnet-sms-prod-dr` `10.21.0.0/16`, `vnet-sms-test-dr` `10.41.0.0/16` | same layouts as their primaries |
| AKS pods (overlay, not in the VNet) | `192.168.0.0/16` per cluster | — |
| AKS services | `172.16.0.0/16`, DNS `172.16.0.10` | — |
| P2S VPN client pool | `10.250.0.0/24` | — |

**Components:**

| Component | Choice | Notes |
|-----------|--------|-------|
| Edge | **Front Door Premium**, two profiles: `afd-sms-nonprod` (endpoints `dev.<sms-domain>`, `test.<sms-domain>`) and `afd-sms-prod` (`app.<sms-domain>`), so WAF and route changes are proven in non-prod before they touch prod | Premium is needed for Private Link origins and the managed WAF rule sets. Routes: `/sms/*` → origin group APIM (caching off, forwarding HTTPS only); `/*` → origin group Web App (cache static assets, not `index.html` / `config.json`). `/actuator/*`, `/v3/api-docs`, `/swagger-ui*` are **not** routed. HTTP → HTTPS redirect, TLS 1.2+, Front Door managed certificates. |
| WAF | Front Door WAF policy, **Prevention** mode (Detection for the first week in dev) | Default Rule Set 2.x + Bot Manager; custom rate-limit rule per client IP on `/sms/*`; request body limit; optional geo filter once client countries are known. Logs to Log Analytics. |
| Gateway | **APIM Standard v2**: inbound **private endpoint** (Front Door Private Link), outbound **VNet integration** in `snet-apim`, public access off | Much cheaper than Premium classic. Premium v2 (full VNet injection) only if a measured need appears. APIM's rate limit keys on the client IP from `X-Forwarded-For` / `X-Azure-ClientIP` (Front Door), not the connection IP; it accepts only requests carrying our Front Door id (`X-Azure-FDID` check) as defence in depth. |
| AKS | **Private cluster**, Azure CNI **Overlay** with **Cilium** (network policy), `outboundType: userDefinedRouting`, no public LB | Nodes in `snet-aks-nodes`; pods get overlay IPs, so the subnet only sizes for nodes. Ingress: **App Routing add-on** (managed NGINX) on an **internal** load balancer with a static IP in `snet-aks-ingress`; TLS certificate from Key Vault (`api.prod.sms.internal`, private CA). Cilium policies: default deny per namespace, allow ingress-controller → service pods, pods → PostgreSQL / Key Vault PEs, pods → firewall for the allowed FQDNs. |
| Web App | Inbound **private endpoint** (Front Door Private Link), public access off | No outbound VNet integration needed (it only serves static files). Deployment by the build agents from inside the VNet (the SCM site is private too). |
| PostgreSQL Flexible Server | **Private endpoint** in `snet-private-endpoints`, public access off | Private endpoint rather than a delegated subnet, so the same DNS / firewall pattern applies to every PaaS service and the server can be moved between VNets. |
| Key Vault, ACR | **Private endpoints**, public access off | ACR must be **Premium** for private endpoints. AKS pulls images through the PE. |
| Firewall | **Azure Firewall Standard** in the hub (shared by dev, test and prod), **DNS proxy on** | Standard gives FQDN filtering in network rules and threat intelligence. Premium (TLS inspection, IDPS) only if a client's compliance requires it. Firewall policy in Bicep (rule collection groups below). |
| Routing | Route tables: spoke subnets `0.0.0.0/0` → firewall private IP; `GatewaySubnet` spoke prefixes → firewall (VPN users are inspected); spoke → other spoke → firewall (denied there) | `snet-private-endpoints` has private-endpoint network policies enabled so NSGs apply. |
| DNS | VNet DNS servers = firewall private IP; firewall forwards to Azure DNS. **Private DNS zones** in the hub resource group, linked to hub (and spokes): `privatelink.postgres.database.azure.com`, `privatelink.vaultcore.azure.net`, `privatelink.azurecr.io`, `privatelink.azurewebsites.net`, `privatelink.azure-api.net`, `privatelink.<region>.azmk8s.io`, and `sms.internal` (ingress records `api.prod.sms.internal`, `api.dev.sms.internal`). **DNS Private Resolver** inbound endpoint for VPN clients. | Public DNS: `app` / `dev` CNAME to the Front Door endpoints (+ `_dnsauth` TXT for validation). |
| Operator / developer access | **VPN Gateway, point-to-site, Entra authentication** (`VpnGw1AZ`) | Needed for `kubectl` on the private cluster, the dev Key Vault (`azure` profile from a laptop, §10.1), and the dev PostgreSQL. Bastion subnet reserved; deploy it only if VM jump hosts appear. Prod: VPN users get read-only RBAC; changes go through pipelines. |
| Pipelines | **Managed DevOps Pools** with VNet injection in `snet-build` | Private AKS API, private ACR, Web App SCM and Key Vault are reachable only from inside the network. Microsoft-hosted agents can still run build/test jobs that need no private access. |
| NSGs | One per subnet, deny by default | `snet-aks-ingress`: allow 443 from `snet-apim` only. `snet-private-endpoints`: 5432 from `snet-aks-nodes` (+ VPN pool in dev), 443 from AKS / APIM / `snet-build` / VPN pool. `snet-apim`: outbound 443 to `snet-aks-ingress` and the PE subnet. |
| Logs | Firewall (structured logs), Front Door / WAF, APIM, **VNet flow logs** → Log Analytics + Traffic Analytics | NSG flow logs are being retired; use VNet flow logs. |
| Guardrails | Azure Policy on the spoke resource groups | Deny public IPs; deny public network access on PostgreSQL, Key Vault, ACR, Web App, APIM; require private DNS zone groups on private endpoints. |

**Firewall rules** (policy `afwp-sms`, everything not listed is denied and logged):

| Rule collection | Source | Allow |
|-----------------|--------|-------|
| `aks-required` (application) | `snet-aks-nodes` (prod, dev) | FQDN tag `AzureKubernetesService`; `mcr.microsoft.com`, `*.data.mcr.microsoft.com`; `packages.microsoft.com` (node image updates); NTP `ntp.ubuntu.com` (network rule, UDP 123) |
| `sms-runtime` (application) | `snet-aks-nodes`, `snet-apim` | Entra External ID metadata and signing keys `*.ciamlogin.com`, `login.microsoftonline.com` (services and `validate-jwt` fetch JWKS); Application Insights / Azure Monitor ingestion `*.in.applicationinsights.azure.com`, `*.monitor.azure.com`, `*.ods.opinsights.azure.com`, `*.oms.opinsights.azure.com`; phase 2: `graph.microsoft.com`, Service Bus via private endpoint (no rule) |
| `build` (application) | `snet-build` | `dev.azure.com`, `*.dev.azure.com`, `pkgs.dev.azure.com`, `*.vsassets.io`; Maven Central `repo.maven.apache.org`, `repo1.maven.org`; npm `registry.npmjs.org`; OWASP scan `services.nvd.nist.gov`, `*.ossindex.sonatype.org`; Testcontainers images `registry-1.docker.io`, `auth.docker.io`, `production.cloudflare.docker.com`; `login.microsoftonline.com`, `management.azure.com`; scanner tools / databases unless baked into the pool image (§17.9) |
| `deny-cross-env` (network, highest priority) | any pair of `10.20.0.0/15` (prod + prod-dr), `10.30.0.0/16` (dev), `10.40.0.0/15` (test + test-dr) | **Deny** |
| `vpn` (network) | `10.250.0.0/24` | dev spoke: 443, 5432; test spoke: 443 (AKS API, Key Vault), 5432 for the ops group only; prod spoke: 443 to the AKS API PE only |

**Request path:** browser → Front Door (TLS, WAF) → Private Link → APIM private endpoint (`validate-jwt`,
rate limit, routing) → APIM outbound integration → internal ingress `https://api.prod.sms.internal`
(TLS) → service pod (validates the token again). Database and Key Vault traffic stays on private
endpoints; outbound internet (Entra keys, telemetry) leaves only through the firewall.

**Cost notes** (approximate list prices, confirm in the Azure pricing calculator before ordering):
the network fixed cost is dominated by Azure Firewall Standard (~USD 900 / month), APIM Standard v2
(~700 per instance, one per environment), Front Door Premium (~330 base per profile, two profiles, + traffic), the VPN gateway
(~150–200) and the DNS Private Resolver (~180 per endpoint). Ways to cut non-prod cost if needed: one hub
for all environments (already the plan), firewall **Basic** instead of Standard while only dev exists,
APIM Developer tier for dev (no SLA), one Front Door profile for everything (loses the non-prod WAF stage), drop the DNS Private Resolver by using a hosts file for VPN users.

**Phase 2 options:** custom sign-in domain `login.<sms-domain>` for External ID (uses Front Door);
per-client IP allow-lists as WAF custom rules; Azure Firewall Premium if a client requires TLS
inspection; DDoS Network Protection only if public IPs other than the firewall's are ever added
(Front Door already absorbs layer-7 floods).

### 10.3 High availability and disaster recovery

![Disaster recovery](images/disaster-recovery.png)

Diagram source: `images/disaster-recovery.svg`.

Three layers, each covering a different kind of failure:

| Layer | Protects against | How |
|-------|------------------|-----|
| **1. Zone redundancy** (in the primary region) | A datacenter / availability zone failure | Every test and prod component spread over 3 availability zones; automatic, no data loss. |
| **2. Regional DR** (secondary region, test and prod) | Loss of the whole primary region | **Pilot light** in a secondary region of the **same geography** (student data stays in the country / data boundary): data replicated continuously, compute created by the same Bicep and pipelines on failover. |
| **3. Backups** | Data corruption, a bad migration, accidental or malicious deletion (DR replication would copy those) | PostgreSQL point-in-time restore + long-term immutable backups, Key Vault soft delete + purge protection, resource locks, everything else rebuilt from Git. |

**Targets** (proposed; confirm with the business, they drive cost):

| Environment | Zone failure | Region failure (RTO / RPO) | Logical corruption / deletion |
|-------------|--------------|----------------------------|-------------------------------|
| prod | No downtime beyond seconds, RPO 0 | **RTO 4 h, RPO 15 min** | Restore to any point in the last **35 days**; monthly backups kept **7 years** (school records; confirm the legal retention) |
| test | No downtime beyond seconds, RPO 0 | **RTO 8 h, RPO 15 min** (same mechanism as prod; slower because nobody is paged out of hours) | PITR 14 days; no long-term backups (no real data) |
| dev | Not covered | **None**: rebuild from Bicep when the region is back; dev data is disposable | PITR 7 days |

Regions: primary `<primary-region>` and secondary `<secondary-region>`: the primary's Azure **paired region**
if it has one in the same geography (paired regions get sequential platform updates and are recovered
first in a wide outage), otherwise another region in the same geography that supports availability zones
and every service below.

**Layer 1: zone redundancy in the primary region (test and prod;** test uses the same settings with
smaller node sizes, the smallest General Purpose PostgreSQL size and fewer instances where noted):

| Component | Setting |
|-----------|---------|
| AKS | System and user node pools across zones 1, 2, 3; ≥ 3 nodes per pool; `topologySpreadConstraints` by zone and ≥ 2 replicas per service; PodDisruptionBudget `minAvailable: 1`; Standard tier (uptime SLA). |
| PostgreSQL Flexible Server | **Zone-redundant high availability** (standby in another zone, synchronous replication, automatic failover ~1–2 min, RPO 0). General Purpose tier (HA is not available on Burstable). |
| APIM | Standard v2 with ≥ 2 units; zone redundancy if the tier supports it in the region, otherwise this is the one component whose zone outage costs minutes (§16). |
| Web App | Premium v3 plan, **zone redundant**, ≥ 3 instances. |
| Azure Firewall, VPN Gateway (`VpnGw1AZ`), internal load balancer | Deployed across zones (zone-redundant SKUs; Standard public IPs). |
| ACR (Premium), Key Vault, Front Door, private DNS zones, Entra External ID | Zone redundant / global by the platform; nothing to configure except ACR **zone redundancy on**. |

**Layer 2: regional DR (pilot light), test and prod:**

The table describes prod; **test has an identical copy** (`vnet-sms-test-dr` `10.41.0.0/16`, replica of the
test server, `kv-sms-test-dr`, a `test-dr` pipeline stage) at smaller sizes. Both DR spokes share the DR hub.
Test's DR exists so the runbook, the Bicep and the pipelines are exercised regularly on a real copy of the
prod topology without risking prod.

What runs in the secondary region **all the time** (cheap: data and network, not compute):

| Component | Secondary-region setup | Replication |
|-----------|------------------------|-------------|
| PostgreSQL | **Cross-region read replica** of the prod server (same size, HA off until promoted), private endpoint in the DR spoke. Use the server's **virtual endpoints** (a writer endpoint that follows promotion) as the JDBC host, so `student-db-url` / `staff-db-url` do not change at failover. | Asynchronous, typically seconds of lag → RPO well under 15 min. Alert when lag > 5 min. **Geo-redundant backup** is also enabled (must be chosen when the server is created) as a second line. |
| ACR | **Geo-replication** to the secondary region (Premium). | Automatic; images are already there when the DR cluster pulls. |
| Key Vault | Separate vault `kv-sms-prod-dr` with the **same secret names**, private endpoint in the DR spoke. Bicep writes generated values; a nightly pipeline job copies the operator-set values (`entra-*`, `appinsights-*`) from `kv-sms-prod`. Services in DR point `AZURE_KEYVAULT_ENDPOINT` at it. | Azure's built-in Key Vault replication is read-only during a Microsoft-declared outage and not under our control, so we do not rely on it. |
| Network | DR hub `vnet-sms-hub-dr` `10.11.0.0/22` and DR spokes `vnet-sms-prod-dr` `10.21.0.0/16` and `vnet-sms-test-dr` `10.41.0.0/16` with the same subnets as §10.2, NSGs, route tables (pointing at the DR firewall IP), private endpoints for the replica, vault and ACR replica. **No firewall, VPN gateway or resolver running** (created at failover). Global VNet peering hub ↔ DR hub for operators and replication checks. The private DNS zones are global and are linked to the DR VNets too. | — |
| Front Door | Already global. Each origin group gets a **second origin with priority 2** (DR APIM, DR Web App), added **disabled** until those exist; health probes on the primary. | — |
| Monitoring | A Log Analytics workspace in the secondary region for DR resources; alerts (replica lag, backup failures) also go to the operators' email / Teams. | — |
| IaC and pipelines | `sms-ops` Bicep takes the region as a parameter (`main.bicep -p region=dr`); every service pipeline has `test-dr` and `prod-dr` stages that are skipped unless a failover variable is set. Images are promoted to both ACR replicas automatically. | Git (Azure DevOps) is the source of truth; Azure DevOps is a global SaaS outside the failed region. |

What is **created at failover** by the pipelines (all stateless, rebuilt from Git): Azure Firewall + policy
and VPN gateway in the DR hub, the private AKS cluster, APIM Standard v2 (with its policies and APIs
imported from the services' OpenAPI documents), the Web App (deployed from the last release artifact),
and the Private Link approvals for Front Door. AKS holds no state (no persistent volumes), so a new cluster
plus Helm releases is a complete restore.

**Failover runbook** (`sms-ops/dr/failover.md` + `failover.ps1`; declared by the on-call operator, never
automatic, because promoting the replica splits the database from the primary):

1. Declare the incident; freeze deployments to prod. Note the replica lag at that moment (= data loss).
2. **Promote** the PostgreSQL read replica (it becomes a standalone writable server; the writer virtual
   endpoint follows). Enable zone-redundant HA on it.
3. Run `sms-ops` Bicep for the DR region with `failover=true`: firewall, VPN gateway, AKS, APIM, Web App
   (≈ 30–60 min; done in parallel).
4. Run the `prod-dr` stage of each pipeline: Helm deploy of `student-service` / `staff-service` (images from
   the ACR replica, secrets from `kv-sms-prod-dr`), APIM API import and policies, UI deploy.
   Flyway runs on start-up against the promoted (writable) server and finds nothing to migrate.
5. Approve the Front Door Private Link connections, **enable** the DR origins and **disable** the primary
   ones. `app.<sms-domain>` does not change; MSAL redirect URIs and `config.json` stay valid.
6. Smoke test (sign in as each role, list students / staff), then announce recovery. Users only need to
   sign in again if their token expired.

**Failback** (planned, in a maintenance window, after the primary region is healthy): rebuild the
primary server as a **read replica of the DR server**, let it catch up, then repeat the runbook in the
other direction and tear the DR compute down again. Never point both regions at writable databases.

**Layer 3: backups and protection against deletion:**

| Item | Setting |
|------|---------|
| PostgreSQL PITR | Backup retention **35 days** (prod), 7 days (dev). Restore creates a **new server** (`…-restore-<time>`): point the `*-db-url` secret at it (or move the virtual endpoint), restart the service. Used for a bad migration or data corruption, which replication would copy to DR. |
| PostgreSQL long-term | Azure Backup vault for PostgreSQL Flexible Server: monthly backup kept 7 years, **immutable** vault, soft delete on, in the DR region (cross-region). |
| Per-subscription restore | Because every row has `subscription_id`, one client's data can be restored by restoring to a side server and copying that subscription's rows back (script in `sms-ops/dr/`). |
| Key Vault | Soft delete 90 days + purge protection (already in §10.1). |
| Resource locks | `CanNotDelete` locks on the prod data resource groups (PostgreSQL, Key Vault, ACR, Backup vault, networks). Removing a lock needs an Owner and is logged. |
| Everything else | Rebuilt from Git: Bicep (`sms-ops`), Helm charts and pipelines (service repos), APIM policies, Entra setup scripts and `registry.yaml`. Images can be rebuilt from tags. |
| Entra External ID | Microsoft-run, global. Users, roles and attributes are not backed up by us; `sms-ops` scripts and `registry.yaml` can re-create the configuration; a weekly export of users (id, email, role, `sms_*` attributes) to the Backup storage account supports recovery from bulk mistakes. |

**Application rules that make DR work** (already true; keep them):

- Services are **stateless**: no local files, no in-memory sessions (the token is the session), no
  persistent volumes. Anything stateful goes to PostgreSQL or, later, a geo-replicated service.
- One writable database at a time; services must not start against a read-only replica (Flyway fails fast,
  which is the desired behaviour).
- No region names, server names or IPs in code or `application*.yml`: only Key Vault secrets and the vault
  address (§10.1), so the same image runs in either region.
- Phase 2 Service Bus: Premium namespace with **geo-replication** (or Geo-DR alias) to the same secondary
  region; an outbox table in each service so no event is lost while the namespace fails over.

**Drills:** a restore test (PITR to a side server, checksum row counts) **monthly** by pipeline in test
and prod; a full regional failover **and failback** of **test every quarter** (also after any change to the
DR Bicep or runbook), and of **prod twice a year**, run only after the same steps passed in test, measuring
the real RTO and RPO against the targets. Results go into `sms-ops/dr/drill-log.md`.

**Cost of DR** (approximate, confirm in the pricing calculator): the always-on part, for each of test and
prod, is the PostgreSQL replica (same compute as its primary), the DR Key Vault, the ACR geo-replica (≈ one more Premium registry
fee), DR VNets (free) and backup storage. The expensive pieces (firewall, APIM, AKS, VPN) cost nothing
until a failover or a drill (a test drill runs them for a few hours). To save money, the test replica can be
replaced by geo-redundant backup restore (RPO ≤ 1 h, slower RTO), at the price of rehearsing a different
procedure than prod's. Moving to **warm standby** later (DR AKS, APIM and Web App running at minimum size,
Front Door failing over automatically, RTO < 30 min) roughly doubles the compute bill; do it only when a
contract requires it.

---

## 11. Phase 1 operations (`sms-ops`)

| Script | Does |
|--------|------|
| `tenants/registry.yaml` | Version-controlled list of subscriptions (id, code, name, plan, status) and their schools (id, code, name). Source of truth until `organization-service` exists. |
| `new-subscription.ps1` | Generates the UUID, adds the registry entry. |
| `new-school.ps1` | Generates the UUID, adds it to the registry, inserts the `schools` row in `sms_staff`. |
| `new-user.ps1 -Email -Role -Subscription [-School] [-Federated]` | Creates the local Entra account (or, for federated users, updates the existing object), assigns the app role, sets `sms_subscription` / `sms_school`. |
| `new-users-from-csv.ps1` | Same as `new-user` for the "Export pending" CSV from the UI. |
| `disable-user.ps1`, `suspend-subscription.ps1` | Block sign-in in Entra (one user / all users of a subscription). |

Scripts use Microsoft Graph PowerShell and are run by the operator with an admin account. They
validate role / school / subscription against `registry.yaml` before writing, because a wrong
attribute value means the user sees nothing (services return `403` with a clear message).

---

## 12. Security notes

- No passwords in SMS; all credentials live in Entra External ID (or the client's identity provider).
- Tokens are verified with Entra's public keys by APIM **and** by each service (issuer, audience,
  expiry, signature).
- The tenant always comes from the verified `sms_subscription` claim. The only client-chosen scope
  is `X-School-Id`, ignored for school-level users and checked against the subscription for
  subscription-wide users.
- "Assignment required" on the enterprise app: no app role → no token.
- Front Door (with WAF) is the only public entry point; APIM and every origin are reachable only over
  Private Link. Services have no public ingress; outbound traffic is restricted to an FQDN allow-list
  on Azure Firewall, and the dev, test and prod spokes cannot reach each other (§10.2).
- No secrets in repos, images, Helm values or pipeline variables. Database and Azure resource
  settings are in Key Vault, read with Workload Identity (§10.1); a secret scanner (for example
  gitleaks) runs in every repo's pipeline. Secret values are never logged.
- Role / attribute changes take effect at the next token refresh (≈ 1 h). To cut a user off
  immediately, disable the account in Entra.
- The UI keeps tokens in MSAL's cache (session storage by default).

---

## 13. Test checklist

`common-service` (unit tests):

- [ ] Each role maps to exactly the permissions in §3.3; UI `permissions.ts` matches (contract test).
- [ ] Token without `roles` / `sms_subscription` → 403; school-level role without `sms_school` → 403.
- [ ] `SchoolScope`: school-level user ignores `X-School-Id`; subscription-wide user gets it or "all".

Each service (`@SpringBootTest` + `MockMvc` + `spring-security-test` `jwt()` with claims,
Testcontainers PostgreSQL):

- [ ] Search as STUDENT → 403; as TEACHER → 200.
- [ ] Tenant isolation: nothing of subscription X is visible with a token of subscription Y.
- [ ] School scope: a teacher of school A cannot see school B of the same subscription.
- [ ] SUBSCRIPTION_ADMIN sees all its schools without `X-School-Id`, one school with it.
- [ ] Profile creation: allowed roles only (`REGISTER_*`); duplicate email in subscription → 409.
- [ ] `/me` links a `PENDING_LOGIN` profile by email on first call, only within the same subscription.
- [ ] `staff-service`: `X-School-Id` of a school outside the subscription → 403.

Configuration (after deployment to dev):

- [ ] With the `azure` profile each service starts using only `AZURE_KEYVAULT_ENDPOINT`; no database
      password or issuer value is present in the image, Helm values or pod environment.
- [ ] `student-service` cannot read `staff-db-*` secrets and vice versa (403 from Key Vault).
- [ ] Rotating a secret and restarting the service picks up the new value.
- [ ] The default profile still starts locally against Docker Compose without Azure access.

APIM (after deployment):

- [ ] No / invalid / expired token → 401; the UI calls `/sms/*` on its own Front Door hostname.

Disaster recovery (test and prod, before go-live and then on schedule):

- [ ] Killing a node / zone in AKS keeps both services answering; PostgreSQL HA failover completes in
      ~2 min and the services reconnect without a restart.
- [ ] PITR restore to a side server works and row counts match (monthly pipeline).
- [ ] Replica lag alert fires when lag > 5 min.
- [ ] Full regional failover drill meets RTO 4 h / RPO 15 min; failback works; results logged.
- [ ] `kv-sms-prod-dr` / `kv-sms-test-dr` hold every secret name of `kv-sms-prod` / `kv-sms-test` (nightly
      sync job check).
- [ ] Quarterly failover + failback drill of test passes before the prod drill is scheduled.

Network (after deployment):

- [ ] APIM, Web App, PostgreSQL, Key Vault, ACR and the AKS API are unreachable from the internet
      (only `app.<sms-domain>` answers, via Front Door).
- [ ] `/actuator/health`, `/v3/api-docs` and `/swagger-ui.html` are not reachable through Front Door.
- [ ] A WAF test request (e.g. a SQL-injection pattern) is blocked and logged.
- [ ] A pod cannot reach an FQDN outside the firewall allow-list; a dev pod cannot reach prod addresses.
- [ ] Services fetch the Entra signing keys through the firewall (token validation works).

React UI (manual, sign in as each role):

- [ ] Menu shows exactly §3.4; forbidden URL → "Not allowed".
- [ ] Signed-in user without a role sees the "No access yet" page.
- [ ] School switcher lists only the subscription's schools and filters the lists.
- [ ] Sign out clears the session; expired session triggers MSAL sign-in.

---

## 14. Implementation order

1. **Entra (dev):** create the external tenant, `sms-app` registration, app roles, custom
   attributes, token claims, "assignment required", user flow. Also create the dev Key Vault
   `kv-sms-dev` with the secrets of §10.1 and the developers' read access. Confirm the items in §16.
2. **`parent-service` repo:** parent POM; then **`common-service` repo:** shared library on top of it;
   both with pipelines publishing to the `sms-maven` feed.
3. **`staff-service`:** skeleton from the updated cookie-cutter, Flyway (`schools`, `staff_profiles`),
   endpoints, tests.
4. **`student-service`:** same pattern.
5. **`sms-ops`:** registry and scripts (§11); onboard a test subscription with two schools.
6. **`sms-ui-app`:** MSAL, AuthContext, guards, NavBar, school switcher, pages; local end-to-end.
7. **Azure:** Bicep in this order: hub network (firewall + policy, VPN, DNS zones, resolver, build-agent
   subnet), dev spoke (route tables, NSGs), ACR / Key Vault / PostgreSQL with private endpoints, private
   AKS, APIM Standard v2, Web App, Front Door + WAF last (it needs the origins' private endpoints to
   approve). Then pipelines per repo on the Managed DevOps Pool (dev → test → prod promotion; §17, whose own order §17.10 starts the library and CI pipelines before any Azure resource exists). The test
   and prod spokes follow the same templates.
   Test DR first (pilot light, `test-dr` stages, first failover + failback drill), then before prod
   go-live the prod DR pilot light of §10.3 (DR VNets, PostgreSQL replica, ACR geo-replica,
   `kv-sms-prod-dr`, backup vault, resource locks), the `prod-dr` pipeline stages and a first failover drill.
8. Leave `auth-service` unused until phase 2; update `CLAUDE.md`.

---

### 14.1 Status (2026-10-23)

| Item | State |
|------|-------|
| `parent-service` | Built and installed locally. Not yet published to the `sms-maven` feed (no pipeline). |
| `common-service` | Built, 18 unit tests pass, installed locally. Not yet published. |
| `student-service` | 3 endpoints + health. Documented OpenAPI + Swagger UI (`/swagger-ui.html`). 32 unit tests (service, validation, controller with the real security chain; no Docker) and 19 integration tests against PostgreSQL (Testcontainers, including the Swagger document) pass. Boots locally with Docker Compose. |
| `staff-service` | 3 endpoints + `/sms/schools` + health. Documented OpenAPI + Swagger UI. 43 unit tests and 18 integration tests pass. Boots locally. |
| `sms-ui-app` | Pages, guards, menu, school switcher, API layer. 27 unit tests pass, production build works, `npm audit` clean. Not run against a real Entra tenant. |
| Not started | Network (hub / spokes, firewall, Front Door, VPN; designed in §10.2), HA / DR setup (designed in §10.3), Entra tenant and app registration, Key Vault, `sms-ops` (scripts, Bicep, APIM policies), Helm charts, Azure DevOps pipelines, the Docker images (Dockerfiles exist, not built), the cookie-cutter update, `organization-service`. |
| Not verified | Real Entra tokens (custom attributes and app roles in the access token, §16), the `azure` profile against a real Key Vault. |

---

## 15. Phase 2 and roadmap

**Automation (replaces the manual steps of §11):**

| Item | Detail |
|------|--------|
| `organization-service` | Owns subscriptions (plan, `max_schools`, status, dates) and schools; replaces `registry.yaml` and the `schools` table in `staff-service` (publishes `SchoolCreated` events). Reuses the `auth-service` repo under a new name. |
| Provisioning via Graph | Creating a profile automatically creates / invites the Entra user, assigns the app role and sets attributes. Either each service does it for its own user types, or one small provisioning component does all Graph calls (fewer services holding directory-write rights). Decide in phase 2. |
| Federated first sign-in | `POST /me/activate` assigns role and attributes automatically from the pending profile. |
| Suspension | Suspending a subscription blocks its users in Entra automatically. |
| Multiple roles / schools per user | If needed (teacher at two schools, parent of children in two schools), move from single attributes to Entra groups or a custom claims provider. |

**Later services** (each with its own database and `subscription_id` + `school_id` on every table):
`academic-service` (classes, timetable, attendance, exams), `fees-service` (fees, payments — ACID),
`notification-service` (email / SMS from events), `billing-service` (subscription plans and
platform invoices). Async events go over Azure Service Bus; multi-service workflows use sagas.
Non-PostgreSQL stores only for a measured need: Redis, Cosmos DB / MongoDB (audit logs),
AI Search, Blob Storage.

---

## 16. To confirm in the current Azure documentation

- External ID: app roles and custom user attributes are emitted in the **access token** for our own
  API, and the exact claim names of custom attributes.
- External ID: behaviour of "assignment required" for self-sign-up and for a federated user's first
  sign-in; whether self-service sign-up can be switched off.
- External ID: sign-in options for students without an email address; pricing per monthly active user.
- APIM Standard v2: inbound private endpoint + outbound VNet integration together, Front Door Premium
  Private Link origin support for APIM v2, the required `snet-apim` size / delegation, and its outbound
  dependencies when `0.0.0.0/0` is routed through Azure Firewall.
- Front Door Premium Private Link origin to App Service (Linux) with public access off, and deployment to
  a Web App whose SCM site is private (from Managed DevOps Pools).
- AKS private cluster + `userDefinedRouting` + CNI Overlay with Cilium: the current firewall allow-list
  (FQDN tag contents) and App Routing add-on support for an internal LB with a Key Vault certificate.
- External ID endpoints (`*.ciamlogin.com`) to allow on the firewall for JWKS / OpenID metadata.
- DR (§10.3): the primary / secondary region choice (paired region in the same geography, availability
  zones, every service available); PostgreSQL Flexible Server cross-region read replicas with **private
  endpoints** and **virtual endpoints** across regions, replica promotion behaviour, and that geo-redundant
  backup can be combined with it; Azure Backup long-term retention + immutability for Flexible Server;
  APIM Standard v2 availability-zone support; Web App zone redundancy for the chosen plan; Bicep deploy
  time of a private AKS + APIM v2 in the DR region (fits the 4 h RTO).
- Current prices of Firewall Standard / Basic, Front Door Premium, APIM Standard v2, VPN Gateway, DNS
  Private Resolver (§10.2 cost notes).
- PostgreSQL Flexible Server: passwordless Entra authentication with AKS Workload Identity (an
  option to drop the database password secrets later).
- Spring Cloud Azure Key Vault: exact property names for the property source, how secret names with
  hyphens are exposed as Spring properties (hyphen kept or converted to a dot, which decides the
  `${student-db-url}` style of §10.1), and support for Spring Boot 4.0.
- Key Vault with Workload Identity from Spring (`DefaultAzureCredential`) in AKS, and RBAC role
  assignments at secret scope in Bicep.
- CI/CD (§17): that re-importing an OpenAPI document into an existing APIM API keeps the API-level policy;
  APIM revisions on Standard v2 and calling a non-current revision (`;rev=N`) through the private endpoint;
  ABAC conditions on *User Access Administrator* for a pipeline identity (limit assignable roles);
  GitHub Advanced Security for Azure DevOps pricing and its CodeQL support for Java 21 / TypeScript;
  Managed DevOps Pools custom image support (tools baked in) and Docker availability for Testcontainers.

---

## 17. CI/CD and security pipelines

Every repo has its own Azure DevOps pipeline, and all of them are built from **one set of shared YAML
templates**, so the security gates are the same everywhere and cannot be removed by a single repo.

### 17.1 Pipelines at a glance

| Pipeline | Repo | Agents | Produces |
|----------|------|--------|----------|
| **Infra** (Bicep, one pipeline per layer, §17.4) | `sms-ops` | Microsoft-hosted (ARM only); Managed DevOps Pool for data-plane steps | Hub, spokes, data, platform, edge, DR |
| **APIM config** (§17.7) | `sms-ops` | Microsoft-hosted (ARM) + Managed Pool for smoke tests | Global policy, fragments, named values, backends, products |
| **Ops jobs** (scheduled) | `sms-ops` | Managed Pool | Nightly DR vault sync (§10.3), monthly PITR restore test, weekly Entra user export |
| **Library** (§17.5) | `parent-service`, `common-service` | Microsoft-hosted | Versions in the `sms-maven` feed |
| **Service CI/CD** (§17.6) | `student-service`, `staff-service` | CI Microsoft-hosted; CD Managed Pool | Image in ACR, Helm release on AKS, API in APIM |
| **UI CI/CD** (§17.8) | `sms-ui-app` | CI Microsoft-hosted; CD Managed Pool | `dist/` on the Web App |
| **Templates** | `sms-pipelines` (new repo) | — | Shared stages / jobs / steps, released by tag |

Templates live in their own repo **`sms-pipelines`** (proposed; a folder in `sms-ops` is the alternative),
protected by CODEOWNERS. Repo pipelines `extends:` a template pinned to a tag (`ref: refs/tags/v1.x`), and
the environments have a **required template** check, so a pipeline that skips the gates cannot deploy.

### 17.2 Azure DevOps setup (before any pipeline)

| Item | Setting |
|------|---------|
| Service connections | **Workload identity federation** only, no client secrets. Per environment: `sc-infra-<env>` (Contributor + *User Access Administrator* with an ABAC condition limiting it to the roles we assign: Key Vault Secrets User, AcrPull, …) and `sc-app-<env>` (AcrPush, *AKS RBAC Writer* on namespace `sms`, a custom APIM role for `apis/*` only (§17.7), Web App deploy). The app connection cannot change infrastructure. |
| Environments | `dev`, `test`, `prod`, `test-dr`, `prod-dr`. All: branch control (`main` or release tags only), required template, exclusive lock. test / prod: approvals (QA / ops). prod: business-hours window. DR stages run only when the `failover` variable is set. |
| Branch policies (every repo) | PR to `main` required, ≥ 1 reviewer (2 for `sms-ops` and `sms-pipelines`), CI build validation, comments resolved, no direct push, no force push. |
| Variable groups | Linked to the environment's Key Vault through the service connection; only non-secret values are pipeline variables (§10.1). |
| Artifacts feed `sms-maven` | Maven Central as **upstream source**, so every dependency is fetched through the feed (one place to audit and block); published versions are immutable. npm uses a feed `sms-npm` with npmjs upstream the same way. |
| Audit | Azure DevOps audit log streamed to Log Analytics. |

### 17.3 Bootstrap order

The Managed DevOps Pool sits in the hub's `snet-build`, so it cannot deploy the hub itself. Bicep deploys
through ARM (`management.azure.com`), which is public, and Bicep writes generated secrets into Key Vault
through ARM as well (works with the vault's public access off). So:

1. The `hub` layer runs first on **Microsoft-hosted** agents and creates the Managed DevOps Pool.
2. From then on, every step that needs the data plane of a private resource (ACR push, `kubectl` / Helm on
   the private AKS, Web App SCM deploy, Key Vault reads, smoke tests against private endpoints) runs on the
   **Managed Pool**. Pure ARM steps may stay on Microsoft-hosted agents.

### 17.4 Infra pipeline (`sms-ops`)

Bicep is split into layers with **one pipeline each**, to limit the blast radius of a change:

| Layer | Contents (§10.2, §10.3) |
|-------|-------------------------|
| `hub` | Firewall + policy, VPN gateway, private DNS zones, DNS Private Resolver, `snet-build`, Managed DevOps Pool |
| `spoke` (`-p env=`) | Spoke VNet, subnets, NSGs, route tables, peering |
| `data` | Key Vault, ACR, PostgreSQL with private endpoints; managed identities, role assignments, federated credentials; generated secrets |
| `platform` | Private AKS, APIM instance (§17.7 part 1), Web App |
| `edge` | Front Door profiles + WAF policy (last: approves the origins' private endpoints) |
| `dr` | Pilot light; `failover=true` creates the DR compute (§10.3 runbook) |

Stages of each:

1. **Validate:** `bicep build` + `bicep lint`, **PSRule for Azure** (Azure Well-Architected / security rules)
   or Checkov as the IaC scan; fail on errors.
2. **What-if:** `az deployment … what-if`, result published as a pipeline artifact for the approver.
3. **Deploy** dev → test (approval) → prod (approval). Resource locks on prod data (§10.3) are part of the
   Bicep; the pipeline identity cannot remove them.

### 17.5 Library pipelines (`parent-service`, `common-service`)

- **PR:** `./mvnw verify` (unit tests, JaCoCo gate), `./mvnw verify -Pscan` (OWASP dependency check),
  gitleaks.
- **Release:** a tag `vX.Y.Z` on `main` runs `./mvnw deploy` to `sms-maven` (proposed: tag-based releases,
  no SNAPSHOTs in the feed). Order: `parent-service` → `common-service` → services.
- **Renovate** (proposed) opens the version-bump PRs in the services and keeps third-party versions current.

### 17.6 Service pipeline (one template for every Spring service)

**CI** (PR and `main`, Microsoft-hosted):

1. **Secret scan:** gitleaks; any finding fails the build.
2. **Build and test:** `./mvnw verify` (unit + Testcontainers `*IT`). The template **fails when the
   integration test count is 0** (ITs skip themselves without Docker and would otherwise pass silently).
3. **Coverage** gate (JaCoCo), **SCA** `-Pscan` with a CVSS threshold.
4. **SAST:** proposed **GitHub Advanced Security for Azure DevOps** (CodeQL + secret push protection,
   paid per active committer); free alternative Semgrep (+ gitleaks) or SonarQube Community.
5. **OpenAPI document** generated at build time (e.g. `springdoc-openapi-maven-plugin` during `verify`) and
   published as a build artifact, so APIM later gets exactly the spec of this image.
6. **Image:** `docker build`, **Trivy** scan (fail on HIGH / CRITICAL with a fix available), **SBOM**
   (CycloneDX) attached to the build.
7. **Chart:** `helm lint`, kubeconform, Checkov on the rendered manifests.

**CD** (`main` only, Managed Pool):

1. Push to ACR, tag = git SHA. Every later stage deploys the **same digest**; nothing is rebuilt per
   environment.
2. **dev:** `helm upgrade --install --atomic` → wait for rollout → **APIM API import** (§17.7 part 3) →
   smoke test (health through the internal ingress, `401` through APIM without a token).
3. **test** (approval): the same steps, then an **OWASP ZAP** baseline scan against `test.<sms-domain>`.
4. **prod** (approval, time window): the same steps; APIM import as a new revision (§17.7).
5. **test-dr / prod-dr:** skipped unless `failover` is set; images come from the ACR geo-replica.

Image signing (Notation with a certificate in Key Vault, verified on AKS by an admission policy) is
**deferred** until prod exists; the SBOM and deploy-by-digest are in from the start.

### 17.7 APIM in the pipelines

APIM has three parts with different owners and change rates (§8):

| Part | What | Lives in | Deployed by | Changes |
|------|------|----------|-------------|---------|
| **1. Instance** | APIM Standard v2, inbound private endpoint, outbound VNet integration (`snet-apim`), managed identity, App Insights logger, diagnostics | `sms-ops/bicep/platform` | Infra pipeline, `platform` layer | Rarely |
| **2. Shared config** | Global policy, policy fragments, named values, backends, products | `sms-ops/apim/` | **`apim-config` pipeline** (`sms-ops`, trigger `apim/**`) | When a security / routing rule changes |
| **3. APIs** | `student-api`, `staff-api`: operations from OpenAPI + a small API-level policy | Spec from the service build; policy XML in `sms-ops/apim/apis/<api>/policy.xml` | **Service CD stage**, after the Helm deploy | Every service release |

**Part 2: `apim-config` pipeline**

- *Global policy:* reject requests without our `X-Azure-FDID`; strip inbound `X-Tenant-*` style headers;
  rate limit per client IP from `X-Azure-ClientIP`.
- *Policy fragment* `validate-entra-jwt`: issuer, audience `api://sms-app`, required claim `roles`. Every
  API includes it, so the token rule exists once.
- *Named values:* `entra-issuer`, `entra-audience` **backed by Key Vault** through the APIM managed identity
  (§10.1); `fdid` = the environment's Front Door id.
- *Backends:* `student-backend` → `https://api.<env>.sms.internal/sms/student`, `staff-backend` likewise.
  The only place an environment address appears.
- Stages: validate (XML lint, Bicep what-if) → dev → test (approval) → prod (approval) → negative smoke tests
  (no token → 401; a request not coming through Front Door → rejected).

**Part 3: API import (step of the service CD template, per environment)**

1. Order: Helm deploy and wait for the rollout, **then** import, so a new operation exists on the backend
   before APIM exposes it.
2. Import with Bicep (`Microsoft.ApiManagement/service/apis`, format `openapi+json`, path `sms/student` …)
   using the OpenAPI artifact of the build (§17.6 CI step 5), then apply the API policy (include the JWT
   fragment, set the backend). The service pipeline reads `sms-ops` as a **repository resource pinned to a
   tag**, so policies stay owned by `sms-ops`.
3. Policies only at **global and API level**, never at operation level: a re-import replaces operations and
   would drop operation policies.
4. test / prod: import as a **new APIM revision**, smoke-test it via `;rev=N` from the Managed Pool, then make
   it current. Rollback = make the previous revision current.
5. `/v3/api-docs` is never routed by Front Door (§10.2); the spec reaches APIM only through the pipeline.

**Permissions:** `sc-app-<env>` gets a **custom role** allowing writes only to `apis/*` and
`apis/*/policies` (not the built-in *API Management Service Contributor*, which would let a service pipeline
change the global policy). `apim-config` uses `sc-infra-<env>`.

**DR:** the `test-dr` / `prod-dr` stages run `apim-config` and then the API imports against the DR APIM
(§10.3 runbook step 4).

### 17.8 UI pipeline (`sms-ui-app`)

- **CI:** `npm ci`, `npm run typecheck`, `npm test`, `npm audit --audit-level=high`, gitleaks, SAST (as
  §17.6), `npm run build` **once**.
- **CD** (Managed Pool, SCM site is private): per stage write the environment's `public/config.json` (public
  values only: Entra client id, authority, empty `apiBaseUrl`), zip-deploy to the Web App, purge
  `index.html` and `config.json` from Front Door. dev → test (approval, ZAP baseline) → prod (approval).

### 17.9 Security controls by layer

| Layer | Controls |
|-------|----------|
| Identity | Federated service connections, least-privilege per environment and pipeline type, no secrets in Azure DevOps |
| Source | Branch policies, PR review, CODEOWNERS on `sms-pipelines` and Bicep, gitleaks in every pipeline |
| Supply chain | Feed upstreams, templates pinned by tag, SBOM, deploy by digest, image signing (later) |
| Code | SAST, SCA (OWASP dependency check, `npm audit`), Renovate |
| Artifacts | Trivy in the pipeline, Defender for Containers on ACR |
| IaC | PSRule / Checkov, what-if review, Azure Policy guardrails (§10.2: deny public IPs and public access) |
| Runtime | ZAP baseline on test, Defender for Cloud, WAF and APIM logs, Log Analytics alerts |
| Process | Approvals, exclusive locks, prod time window, audit log streaming |

**Firewall:** the scanners download tools and databases (Trivy DB `ghcr.io` / `mirror.gcr.io`; gitleaks,
ZAP, Helm from `github.com`, `objects.githubusercontent.com`, `get.helm.sh`; the SAST bundle). Preferred:
**bake them into the Managed Pool's image** and refresh the Trivy DB through an ACR-cached copy; otherwise
add these FQDNs to the `build` rule collection (§10.2).

### 17.10 Implementation order

1. Commit and push the five repos; create `sms-pipelines` and `sms-ops`; branch policies; feeds.
2. Library pipelines; publish `parent-service` and `common-service` to `sms-maven` (no Azure needed).
3. CI only for both services and the UI (no Azure needed): every PR gets the security gates.
4. Bicep + infra pipelines for hub and dev (hub → spoke → data → platform → edge);
   4b. `apim-config` pipeline right after `platform`.
5. CD to dev for the services (Helm charts written here, APIM import step) and the UI; run the
   "Configuration", "APIM" and "Network" checks of §13.
6. test and prod stages with approvals.
7. DR stages, nightly DR vault sync, monthly PITR test, first failover drill in test (§10.3).

Open decisions (proposed defaults above): SAST tool (GHAS vs Semgrep / SonarQube), `sms-pipelines` vs a
folder in `sms-ops`, image signing now or later, tag-based library versioning.
