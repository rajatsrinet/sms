# student-service

Student profiles of the School Management System. Spring Boot 4, Java 21, PostgreSQL (`sms_student`),
built on `parent-service` and `common-service`.

Students sign in with Microsoft Entra External ID. This service never sees passwords: it validates
the Entra token and authorizes from its claims. A school admin creates a profile by email; the
student is linked to their Entra account (`oid`) on the first `GET /sms/student/me`.

## Endpoints (through API Management; port 8082 locally)

| Method | Path | Permission | Notes |
|--------|------|------------|-------|
| POST | `/sms/student/profile` | `REGISTER_STUDENT` (admin, principal) | creates a `PENDING_LOGIN` profile in the caller's school |
| POST | `/sms/student/search` | `VIEW_STUDENTS` | `{pageNo, pageSize, name?, status?}`; subscription admins see all schools, or one with the `X-School-Id` header |
| GET | `/sms/student/me` | `VIEW_OWN_PROFILE` | the caller's profile; links a pending profile by email on the first call |
| GET | `/actuator/health/**` | public | Kubernetes probes |
| GET | `/v3/api-docs` | public | OpenAPI document, imported into API Management |
| GET | `/swagger-ui.html` | public | Swagger UI. Click **Authorize** and paste an Entra access token for `api://sms-app` to try the calls |

Every operation is documented in the code (`@Operation`, `@ApiResponse`, `@Schema` with descriptions and
examples), including the optional `X-School-Id` header for subscription admins and the error body.

Every table row carries `subscription_id` (tenant, from the token) and `school_id`.

## Run locally

```bash
docker compose up -d          # PostgreSQL on localhost:5434 (sms_student, user/password sms)
./mvnw spring-boot:run        # http://localhost:8082
```

Calling the API needs an Entra access token; set `SMS_ENTRA_ISSUER` to the dev External ID tenant.
`parent-service` and `common-service` must be installed first (`./mvnw install` in each).

## Test

```bash
./mvnw test                            # unit tests only, no Docker (32 tests)
./mvnw verify                          # unit tests + integration tests (19, Testcontainers; needs Docker)
./mvnw test -Dtest=StudentServiceTest#meLinksThePendingProfileWithTheSameEmailOnTheFirstCall
./mvnw verify -Dit.test=StudentApiIT#adminRegistersAStudentInTheirOwnSchool
```

| Test | Covers | Needs |
|------|--------|-------|
| `StudentServiceTest` (Mockito) | what is stored, paging, linking on first sign-in | nothing |
| `StudentRequestValidationTest` | the validation rules of the request bodies | nothing |
| `StudentControllerTest` (`@WebMvcTest`) | the real security chain and error handler with a mocked service: who may call what (403), 401, body validation (400), 409, 404 | nothing |
| `StudentApiIT` | the whole service on PostgreSQL: tenant isolation, school scope, linking, the Swagger document | Docker |

The integration tests skip themselves when Docker is not running, which shows as `Tests run: 0`.

## Configuration

| Where | What |
|-------|------|
| `application.yml` | local defaults: `DB_URL`, `DB_USER`, `DB_PASSWORD`, `SMS_ENTRA_ISSUER`, `SMS_ENTRA_AUDIENCE` |
| `application-azure.yml` | profile `azure` (AKS): database and Entra settings come from Azure Key Vault secrets `student-db-url`, `student-db-username`, `student-db-password`, `entra-issuer`, `entra-audience`. Needs `AZURE_KEYVAULT_ENDPOINT`. |

## Image

```bash
./mvnw verify && docker build -t student-service .
```

Design: `.claude/docs/system-architecture-and-design.md` (section 6) in the workspace.
