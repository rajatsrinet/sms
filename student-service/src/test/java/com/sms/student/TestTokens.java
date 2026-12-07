package com.sms.student;

import java.util.List;
import java.util.UUID;

import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;

import com.sms.common.security.RolePermissions;

/** Builds the tokens Entra would issue, with the permission authorities the resource server derives. */
public final class TestTokens {

    private TestTokens() {
    }

    /** School-level user. */
    public static JwtRequestPostProcessor user(String role, UUID subscription, UUID school, UUID oid, String email) {
        return token(role, subscription, school, oid, email);
    }

    /** Subscription-wide user (no school claim). */
    public static JwtRequestPostProcessor subscriptionAdmin(UUID subscription) {
        return token("SUBSCRIPTION_ADMIN", subscription, null, UUID.randomUUID(), "sub.admin@sms.test");
    }

    public static JwtRequestPostProcessor token(String role, UUID subscription, UUID school, UUID oid, String email) {
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(jwt -> {
                    jwt.claim("oid", oid.toString());
                    jwt.claim("email", email);
                    jwt.claim("name", "Test User");
                    if (role != null) {
                        jwt.claim("roles", List.of(role));
                    }
                    if (subscription != null) {
                        jwt.claim("sms_subscription", subscription.toString());
                    }
                    if (school != null) {
                        jwt.claim("sms_school", school.toString());
                    }
                })
                .authorities(RolePermissions.forRoles(role == null ? List.of() : List.of(role)));
    }
}
