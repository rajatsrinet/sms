package com.sms.common.security;

import static com.sms.common.security.Permission.REGISTER_ADMIN;
import static com.sms.common.security.Permission.REGISTER_PRINCIPAL;
import static com.sms.common.security.Permission.REGISTER_STUDENT;
import static com.sms.common.security.Permission.REGISTER_TEACHER;
import static com.sms.common.security.Permission.VIEW_OWN_PROFILE;
import static com.sms.common.security.Permission.VIEW_STAFF;
import static com.sms.common.security.Permission.VIEW_STUDENTS;

import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * The fixed role to permission mapping. Keep it identical to {@code permissions.ts} in sms-ui-app
 * and to the matrix in the architecture document.
 */
public final class RolePermissions {

    private static final Map<Role, Set<Permission>> MAPPING = new EnumMap<>(Role.class);

    static {
        MAPPING.put(Role.SUPER_ADMIN, EnumSet.of(VIEW_OWN_PROFILE));
        MAPPING.put(Role.SUBSCRIPTION_ADMIN, EnumSet.of(REGISTER_ADMIN, VIEW_STAFF, VIEW_STUDENTS, VIEW_OWN_PROFILE));
        MAPPING.put(Role.ADMIN, EnumSet.of(REGISTER_ADMIN, REGISTER_PRINCIPAL, REGISTER_TEACHER, REGISTER_STUDENT,
                VIEW_STAFF, VIEW_STUDENTS, VIEW_OWN_PROFILE));
        MAPPING.put(Role.PRINCIPAL, EnumSet.of(REGISTER_TEACHER, REGISTER_STUDENT, VIEW_STAFF, VIEW_STUDENTS,
                VIEW_OWN_PROFILE));
        MAPPING.put(Role.TEACHER, EnumSet.of(VIEW_STUDENTS, VIEW_OWN_PROFILE));
        MAPPING.put(Role.STUDENT, EnumSet.of(VIEW_OWN_PROFILE));
    }

    private RolePermissions() {
    }

    public static Set<Permission> of(Role role) {
        return EnumSet.copyOf(MAPPING.get(role));
    }

    /** Permission authorities for the given role names; unknown names are ignored. */
    public static Set<GrantedAuthority> forRoles(Collection<String> roleNames) {
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();
        if (roleNames == null) {
            return authorities;
        }
        for (String name : roleNames) {
            Role.from(name).ifPresent(role -> of(role)
                    .forEach(permission -> authorities.add(new SimpleGrantedAuthority(permission.name()))));
        }
        return authorities;
    }
}
