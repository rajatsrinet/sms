package com.sms.common.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.sms.common.security.Role;
import com.sms.common.security.SmsPrincipal;
import com.sms.common.web.ApiException;

class SchoolScopeTest {

    private static final UUID SUBSCRIPTION = UUID.randomUUID();
    private static final UUID OWN_SCHOOL = UUID.randomUUID();
    private static final UUID OTHER_SCHOOL = UUID.randomUUID();

    private final SchoolScope scope = new SchoolScope();

    private final SmsPrincipal teacher =
            new SmsPrincipal(UUID.randomUUID(), "t@x.com", "T", Role.TEACHER, SUBSCRIPTION, OWN_SCHOOL);
    private final SmsPrincipal subscriptionAdmin =
            new SmsPrincipal(UUID.randomUUID(), "s@x.com", "S", Role.SUBSCRIPTION_ADMIN, SUBSCRIPTION, null);

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    private void requestWithHeader(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (value != null) {
            request.addHeader(SchoolScope.HEADER, value);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @Test
    void schoolLevelUserIgnoresTheHeader() {
        requestWithHeader(OTHER_SCHOOL.toString());

        assertThat(scope.schoolId(teacher)).contains(OWN_SCHOOL);
        assertThat(scope.isFromHeader(teacher)).isFalse();
    }

    @Test
    void subscriptionAdminUsesTheHeader() {
        requestWithHeader(OTHER_SCHOOL.toString());

        assertThat(scope.schoolId(subscriptionAdmin)).contains(OTHER_SCHOOL);
        assertThat(scope.requireSchoolId(subscriptionAdmin)).isEqualTo(OTHER_SCHOOL);
        assertThat(scope.isFromHeader(subscriptionAdmin)).isTrue();
    }

    @Test
    void subscriptionAdminWithoutHeaderMeansAllSchools() {
        requestWithHeader(null);

        assertThat(scope.schoolId(subscriptionAdmin)).isEmpty();
        assertThatThrownBy(() -> scope.requireSchoolId(subscriptionAdmin)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void malformedHeaderIsABadRequest() {
        requestWithHeader("abc");

        assertThatThrownBy(() -> scope.schoolId(subscriptionAdmin)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
