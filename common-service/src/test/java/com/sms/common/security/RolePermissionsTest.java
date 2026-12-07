package com.sms.common.security;

import static com.sms.common.security.Permission.REGISTER_ADMIN;
import static com.sms.common.security.Permission.REGISTER_PRINCIPAL;
import static com.sms.common.security.Permission.REGISTER_STUDENT;
import static com.sms.common.security.Permission.REGISTER_TEACHER;
import static com.sms.common.security.Permission.VIEW_OWN_PROFILE;
import static com.sms.common.security.Permission.VIEW_STAFF;
import static com.sms.common.security.Permission.VIEW_STUDENTS;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

/** The matrix of section 3.3 of the architecture document. */
class RolePermissionsTest {

    @Test
    void eachRoleHasExactlyItsPermissions() {
        assertThat(RolePermissions.of(Role.SUPER_ADMIN)).containsExactlyInAnyOrder(VIEW_OWN_PROFILE);
        assertThat(RolePermissions.of(Role.SUBSCRIPTION_ADMIN))
                .containsExactlyInAnyOrder(REGISTER_ADMIN, VIEW_STAFF, VIEW_STUDENTS, VIEW_OWN_PROFILE);
        assertThat(RolePermissions.of(Role.ADMIN)).containsExactlyInAnyOrder(REGISTER_ADMIN, REGISTER_PRINCIPAL,
                REGISTER_TEACHER, REGISTER_STUDENT, VIEW_STAFF, VIEW_STUDENTS, VIEW_OWN_PROFILE);
        assertThat(RolePermissions.of(Role.PRINCIPAL)).containsExactlyInAnyOrder(REGISTER_TEACHER, REGISTER_STUDENT,
                VIEW_STAFF, VIEW_STUDENTS, VIEW_OWN_PROFILE);
        assertThat(RolePermissions.of(Role.TEACHER)).containsExactlyInAnyOrder(VIEW_STUDENTS, VIEW_OWN_PROFILE);
        assertThat(RolePermissions.of(Role.STUDENT)).containsExactlyInAnyOrder(VIEW_OWN_PROFILE);
    }

    @Test
    void forRolesReturnsPermissionAuthoritiesAndIgnoresUnknownRoles() {
        Set<GrantedAuthority> authorities = RolePermissions.forRoles(List.of("TEACHER", "NOT_A_ROLE"));

        assertThat(authorities).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("VIEW_STUDENTS", "VIEW_OWN_PROFILE");
    }

    @Test
    void forRolesWithNullIsEmpty() {
        assertThat(RolePermissions.forRoles(null)).isEmpty();
    }

    @Test
    void roleLevels() {
        assertThat(Role.SUPER_ADMIN.isPlatform()).isTrue();
        assertThat(Role.SUBSCRIPTION_ADMIN.isSubscriptionWide()).isTrue();
        assertThat(Role.ADMIN.isSchoolLevel()).isTrue();
        assertThat(Role.STUDENT.isSchoolLevel()).isTrue();
        assertThat(Role.from("teacher")).contains(Role.TEACHER);
        assertThat(Role.from("nope")).isEmpty();
    }
}
