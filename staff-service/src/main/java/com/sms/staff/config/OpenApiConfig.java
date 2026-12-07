package com.sms.staff.config;

import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Contact;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * OpenAPI document of the service. The pipeline imports it into API Management; Swagger UI is at
 * {@code /swagger-ui.html}. Use "Authorize" with an Entra access token for the {@code api://sms-app} API.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(title = "staff-service", version = "1.0.0",
                description = "Staff profiles (admins, principals, teachers) and the schools of a subscription, "
                        + "for the School Management System.\n\n"
                        + "Authentication is a bearer access token issued by Microsoft Entra External ID. "
                        + "Its claims decide who the caller is: `roles` (what they may do), `sms_subscription` "
                        + "(the tenant, which no call can cross) and `sms_school` (the school of a school-level user).",
                contact = @Contact(name = "School Management System")),
        security = @SecurityRequirement(name = "bearer"),
        tags = {
                @Tag(name = "Staff", description = "Register, search and read staff profiles"),
                @Tag(name = "Schools", description = "The schools of the caller's subscription")
        })
@SecurityScheme(name = "bearer", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT",
        description = "Entra External ID access token for the sms-app API")
public class OpenApiConfig {
}
