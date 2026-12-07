package com.sms.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;

import com.sms.common.web.ApiException;

class SmsPrincipalTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID SUBSCRIPTION = UUID.randomUUID();
    private static final UUID SCHOOL = UUID.randomUUID();

    private final SmsClaimsProperties claims = new SmsClaimsProperties();

    private Jwt.Builder token() {
        return Jwt.withTokenValue("t").header("alg", "none").issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60)).claim("oid", USER.toString());
    }

    @Test
    void schoolLevelTokenIsReadCompletely() {
        Jwt jwt = token().claim("roles", List.of("TEACHER")).claim("sms_subscription", SUBSCRIPTION.toString())
                .claim("sms_school", SCHOOL.toString()).claim("email", " Anita@Greenwood.EDU ").claim("name", "Anita")
                .build();

        SmsPrincipal principal = SmsPrincipal.from(jwt, claims);

        assertThat(principal.userId()).isEqualTo(USER);
        assertThat(principal.role()).isEqualTo(Role.TEACHER);
        assertThat(principal.subscriptionId()).isEqualTo(SUBSCRIPTION);
        assertThat(principal.schoolId()).isEqualTo(SCHOOL);
        assertThat(principal.email()).isEqualTo("anita@greenwood.edu");
        assertThat(principal.has(Permission.VIEW_STUDENTS)).isTrue();
        assertThat(principal.has(Permission.REGISTER_STUDENT)).isFalse();
    }

    @Test
    void subscriptionAdminNeedsNoSchool() {
        Jwt jwt = token().claim("roles", List.of("SUBSCRIPTION_ADMIN"))
                .claim("sms_subscription", SUBSCRIPTION.toString()).build();

        SmsPrincipal principal = SmsPrincipal.from(jwt, claims);

        assertThat(principal.schoolId()).isNull();
        assertThat(principal.subscriptionId()).isEqualTo(SUBSCRIPTION);
    }

    @Test
    void superAdminNeedsNoSubscription() {
        Jwt jwt = token().claim("roles", List.of("SUPER_ADMIN")).build();

        assertThat(SmsPrincipal.from(jwt, claims).subscriptionId()).isNull();
    }

    @Test
    void emailFallsBackToPreferredUsername() {
        Jwt jwt = token().claim("roles", List.of("SUPER_ADMIN")).claim("preferred_username", "Op@Sms.com").build();

        assertThat(SmsPrincipal.from(jwt, claims).email()).isEqualTo("op@sms.com");
    }

    @Test
    void tokenWithoutRoleIsForbidden() {
        Jwt jwt = token().claim("sms_subscription", SUBSCRIPTION.toString()).build();

        assertForbidden(jwt, "No SMS role");
    }

    @Test
    void tokenWithUnknownRoleIsForbidden() {
        Jwt jwt = token().claim("roles", List.of("JANITOR")).claim("sms_subscription", SUBSCRIPTION.toString()).build();

        assertForbidden(jwt, "No SMS role");
    }

    @Test
    void schoolLevelRoleWithoutSubscriptionIsForbidden() {
        Jwt jwt = token().claim("roles", List.of("ADMIN")).claim("sms_school", SCHOOL.toString()).build();

        assertForbidden(jwt, "sms_subscription");
    }

    @Test
    void schoolLevelRoleWithoutSchoolIsForbidden() {
        Jwt jwt = token().claim("roles", List.of("TEACHER")).claim("sms_subscription", SUBSCRIPTION.toString()).build();

        assertForbidden(jwt, "sms_school");
    }

    @Test
    void malformedIdIsForbidden() {
        Jwt jwt = token().claim("roles", List.of("TEACHER")).claim("sms_subscription", "not-a-uuid")
                .claim("sms_school", SCHOOL.toString()).build();

        assertForbidden(jwt, "not valid");
    }

    @Test
    void claimNamesAreConfigurable() {
        claims.setSubscription("extension_abc_sms_subscription");
        Jwt jwt = token().claim("roles", List.of("SUBSCRIPTION_ADMIN"))
                .claim("extension_abc_sms_subscription", SUBSCRIPTION.toString()).build();

        assertThat(SmsPrincipal.from(jwt, claims).subscriptionId()).isEqualTo(SUBSCRIPTION);
    }

    private void assertForbidden(Jwt jwt, String messagePart) {
        assertThatThrownBy(() -> SmsPrincipal.from(jwt, claims)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(e.getMessage()).contains(messagePart);
        });
    }
}
