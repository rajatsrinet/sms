# staff-service

Staff profiles (admins, principals, teachers) and the phase-1 list of schools of the School Management
System. Spring Boot 4, Java 21, PostgreSQL (`sms_staff`), built on `parent-service` and `common-service`.

Staff sign in with Microsoft Entra External ID. This service never sees passwords: it validates the
Entra token and authorizes from its claims. An admin creates a profile by email; the person is linked
to their Entra account (`oid`) on the first `GET /sms/staff/me`.

## Endpoints (through API Management; port 8083 locally)

| Method | Path | Permission | Notes |
|--------|------|------------|-------|
| POST | `/sms/staff/profile` | `REGISTER_ADMIN` / `REGISTER_PRINCIPAL` / `REGISTER_TEACHER`, by the `role` in the body | creates a `PENDING_LOGIN` profile; subscription admins choose the school with the `X-School-Id` header, which must belong to their subscription |
| POST | `/sms/staff/search` | `VIEW_STAFF` | `{pageNo, pageSize, name?, role?, status?}` |
| GET | `/sms/staff/me` | `VIEW_OWN_PROFILE` | the caller's profile; links a pending profile by email on the first call |
| GET | `/sms/schools` | any signed-in user | active schools of the caller's subscription (feeds the UI's school switcher) |
| GET | `/actuator/health/**` | public | Kubernetes probes |
| GET | `/v3/api-docs` | public | OpenAPI document, imported into API Management |
| GET | `/swagger-ui.html` | public | Swagger UI. Click **Authorize** and paste an Entra access token for `api://sms-app` to try the calls |

Every operation is documented in the code (`@Operation`, `@ApiResponse`, `@Schema` with descriptions and
examples), including the optional `X-School-Id` header for subscription admins and the error body.

The `schools` table is phase-1 reference data: the operator inserts rows (sms-ops `new-school`); there
is no create endpoint. It moves to `organization-service` in phase 2.

## Run locally

```bash
docker compose up -d          # PostgreSQL on localhost:5435 (sms_staff, user/password sms)
./mvnw spring-boot:run        # http://localhost:8083
```

Calling the API needs an Entra access token; set `SMS_ENTRA_ISSUER` to the dev External ID tenant.
`parent-service` and `common-service` must be installed first (`./mvnw install` in each).

To add a school locally:

```sql
INSERT INTO schools (id, subscription_id, code, name, active)
VALUES (gen_random_uuid(), '<subscription uuid>', 'NORTH', 'Greenwood North', TRUE);
```

## Test

```bash
./mvnw test                            # unit tests only, no Docker (43 tests)
./mvnw verify                          # unit tests + integration tests (18, Testcontainers; needs Docker)
./mvnw test -Dtest=StaffServiceTest#principalRegistersOnlyTeachers
./mvnw verify -Dit.test=StaffApiIT#principalCanOnlyRegisterTeachers
```

| Test | Covers | Needs |
|------|--------|-------|
| `StaffServiceTest` (Mockito) | who may register which role, the school check for subscription admins, what is stored, paging, linking | nothing |
| `StaffRequestValidationTest` | the validation rules of the request bodies | nothing |
| `StaffControllerTest`, `SchoolControllerTest` (`@WebMvcTest`) | the real security chain and error handler with a mocked service: 403, 401, body validation (400), 409, 404 | nothing |
| `StaffApiIT` | the whole service on PostgreSQL: tenant isolation, school scope, foreign schools, linking, the Swagger document | Docker |

The integration tests skip themselves when Docker is not running, which shows as `Tests run: 0`.

## Configuration

| Where | What |
|-------|------|
| `application.yml` | local defaults: `DB_URL`, `DB_USER`, `DB_PASSWORD`, `SMS_ENTRA_ISSUER`, `SMS_ENTRA_AUDIENCE` |
| `application-azure.yml` | profile `azure` (AKS): database and Entra settings come from Azure Key Vault secrets `staff-db-url`, `staff-db-username`, `staff-db-password`, `entra-issuer`, `entra-audience`. Needs `AZURE_KEYVAULT_ENDPOINT`. |

## Image

```bash
./mvnw verify && docker build -t staff-service .
```

Design: `.claude/docs/system-architecture-and-design.md` (section 7) in the workspace.
