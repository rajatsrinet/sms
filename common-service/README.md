# common-service

Shared **library** (`com.sms:common-service`, a jar, not a running service) used by every SMS
service. It is infrastructure only: no business logic, no entities. Built on `parent-service`.

Adding the dependency is enough; everything is auto-configured:

```xml
<dependency><groupId>com.sms</groupId><artifactId>common-service</artifactId></dependency>
```

| Package | What it provides |
|---------|------------------|
| `security` | Resource server for Entra tokens (filter chain, `roles` claim to permission authorities), `Role`, `Permission`, `RolePermissions` (the role matrix), `SmsPrincipal` (a controller argument with the signed-in user), `SmsClaimsFilter` (clear 403 when the token lacks role / subscription / school) |
| `tenancy` | `SubscriptionTenantResolver` (Hibernate `@TenantId` from the token's subscription), `SchoolScope` (school from the token, or the `X-School-Id` header for subscription admins) |
| `web` | `ApiError`, `ApiException`, `ApiErrorHandler` (400 / 403 / 409 mapping), `PageResponse` |

## Configuration

```yaml
spring.security.oauth2.resourceserver.jwt:
  issuer-uri: <Entra External ID issuer>
  audiences: api://sms-app
sms.security.claims:          # defaults shown; Entra may prefix custom attributes (extension_<appId>_...)
  subscription: sms_subscription
  school: sms_school
```

## Usage in a controller

```java
@PostMapping("/search")
@PreAuthorize("hasAuthority('VIEW_STUDENTS')")
PageResponse<StudentResponse> search(SmsPrincipal principal, @RequestBody SearchRequest request) { ... }
```

Entities use `@TenantId private UUID subscriptionId;`; Hibernate then filters and stamps every query.

## Keep in sync

`RolePermissions` must match `permissions.ts` in `sms-ui-app` and the matrix in
`.claude/docs/system-architecture-and-design.md` (section 3.3).

## Build

```bash
./mvnw install     # tests + install into the local repository (needs parent-service installed first)
./mvnw deploy      # publish to the Azure Artifacts feed sms-maven (CI)
```
