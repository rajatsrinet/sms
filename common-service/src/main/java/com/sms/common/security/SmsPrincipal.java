package com.sms.common.security;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;

import com.sms.common.web.ApiException;

/**
 * The signed-in user as described by the verified token.
 *
 * @param userId         Entra {@code oid}
 * @param subscriptionId tenant; {@code null} only for {@link Role#SUPER_ADMIN}
 * @param schoolId       {@code null} for {@link Role#SUPER_ADMIN} and {@link Role#SUBSCRIPTION_ADMIN}
 */
public record SmsPrincipal(UUID userId, String email, String name, Role role, UUID subscriptionId, UUID schoolId) {

    public boolean has(Permission permission) {
        return RolePermissions.of(role).contains(permission);
    }

    /**
     * Reads and validates the SMS claims. Throws a 403 {@link ApiException} when the token has no
     * known role, no subscription, or (for a school-level role) no school.
     */
    public static SmsPrincipal from(Jwt jwt, SmsClaimsProperties claims) {
        Role role = roleOf(jwt, claims);
        UUID userId = uuid(jwt, claims.getUserId(), true);
        UUID subscriptionId = uuid(jwt, claims.getSubscription(), !role.isPlatform());
        UUID schoolId = uuid(jwt, claims.getSchool(), role.isSchoolLevel());
        return new SmsPrincipal(userId, email(jwt, claims), jwt.getClaimAsString(claims.getName()), role,
                subscriptionId, schoolId);
    }

    private static Role roleOf(Jwt jwt, SmsClaimsProperties claims) {
        List<String> names = jwt.getClaimAsStringList(claims.getRoles());
        if (names != null) {
            for (String name : names) {
                var role = Role.from(name);
                if (role.isPresent()) {
                    return role.get();
                }
            }
        }
        throw forbidden("No SMS role is assigned to this account");
    }

    private static UUID uuid(Jwt jwt, String claim, boolean required) {
        String value = jwt.getClaimAsString(claim);
        if (value == null || value.isBlank()) {
            if (required) {
                throw forbidden("Token claim '" + claim + "' is missing");
            }
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException e) {
            throw forbidden("Token claim '" + claim + "' is not valid");
        }
    }

    private static String email(Jwt jwt, SmsClaimsProperties claims) {
        String email = jwt.getClaimAsString(claims.getEmail());
        if (email == null || email.isBlank()) {
            email = jwt.getClaimAsString("preferred_username");
        }
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    private static ApiException forbidden(String message) {
        return new ApiException(HttpStatus.FORBIDDEN, message);
    }
}
