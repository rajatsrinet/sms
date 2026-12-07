# parent-service

Maven **parent POM** of the School Management System (`com.sms:parent-service`). It contains no code.
Every Java repo (`common-service`, `student-service`, `staff-service`, ...) uses it as its `<parent>`.

It defines, once for all services:

- Spring Boot 4.0.0 (inherited from `spring-boot-starter-parent`) and Java 21
- versions of libraries Spring Boot does not manage: `common-service`, Spring Cloud Azure (Key Vault
  starter), springdoc
- plugins: `maven-enforcer-plugin` (Java 21, Maven 3.9), JaCoCo, Failsafe (runs the `*IT` integration tests)
- profile `scan`: OWASP dependency-check, fails the build at CVSS 7 or higher
- the Azure Artifacts feed `sms-maven` to publish to

## Fixing a vulnerability

Raise the Spring Boot parent version or override the library version in `<properties>`, release a new
version, then update `parent-service` in `common-service` and in each service.

## Build and publish

```bash
./mvnw install                 # into the local repository (for local development)
./mvnw deploy                  # publish to the Azure Artifacts feed sms-maven (CI)
./mvnw verify -Pscan           # dependency vulnerability scan (CI)
```

Release order: `parent-service` -> `common-service` -> services.

To use it from another repo, add the feed to `~/.m2/settings.xml`:

```xml
<server><id>sms-maven</id><username>any</username><password>${env.AZURE_ARTIFACTS_TOKEN}</password></server>
<repository><id>sms-maven</id>
  <url>https://pkgs.dev.azure.com/rajatshrinet/sms-001/_packaging/sms-maven/maven/v1</url></repository>
```

See `.claude/docs/system-architecture-and-design.md` (section 5) in the workspace.
