package com.sms.student.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.sms.common.security.Role;
import com.sms.common.security.SmsPrincipal;
import com.sms.common.security.SmsSecurityAutoConfiguration;
import com.sms.common.web.ApiException;
import com.sms.common.web.PageResponse;
import com.sms.common.web.SmsWebAutoConfiguration;
import com.sms.student.TestTokens;

/**
 * The HTTP layer with the real SMS security chain and error handler, and a mocked service. Needs no
 * database or Docker, so it runs on every build.
 */
@WebMvcTest(StudentController.class)
@ImportAutoConfiguration({ SmsSecurityAutoConfiguration.class, SmsWebAutoConfiguration.class })
class StudentControllerTest {

    private static final String BODY = """
            {"email":"asha@sms.test","firstName":"Asha","lastName":"Rao","dateOfBirth":"2012-04-09"}""";

    private final UUID subscription = UUID.randomUUID();
    private final UUID school = UUID.randomUUID();

    /** The slice does not load Spring Security's web setup (the full application does, through Boot). */
    @TestConfiguration
    @EnableWebSecurity
    static class WebSecurityEnabler {
    }

    @Autowired
    MockMvc mvc;

    @MockitoBean
    StudentService service;

    // the resource server needs a decoder; real tokens are not used here
    @MockitoBean
    JwtDecoder jwtDecoder;

    private StudentResponse response(StudentStatus status) {
        return new StudentResponse(UUID.randomUUID(), school, null, "asha@sms.test", "Asha", "Rao",
                LocalDate.of(2012, 4, 9), status, Instant.parse("2026-10-23T10:00:00Z"));
    }

    // ---- POST /sms/student/profile

    @Test
    void adminRegistersAStudentAndTheServiceGetsThePrincipalFromTheToken() throws Exception {
        UUID oid = UUID.randomUUID();
        when(service.create(any(), any())).thenReturn(response(StudentStatus.PENDING_LOGIN));

        mvc.perform(post("/sms/student/profile").with(TestTokens.user("ADMIN", subscription, school, oid, "Admin@Sms.Test"))
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PENDING_LOGIN")))
                .andExpect(jsonPath("$.email", is("asha@sms.test")))
                .andExpect(jsonPath("$.dateOfBirth", is("2012-04-09")));

        ArgumentCaptor<SmsPrincipal> principal = ArgumentCaptor.forClass(SmsPrincipal.class);
        ArgumentCaptor<CreateStudentRequest> request = ArgumentCaptor.forClass(CreateStudentRequest.class);
        verify(service).create(principal.capture(), request.capture());
        assertPrincipal(principal.getValue(), oid, "admin@sms.test");
        assertThat(request.getValue().firstName()).isEqualTo("Asha");
    }

    private void assertPrincipal(SmsPrincipal principal, UUID oid, String email) {
        assertThat(principal.userId()).isEqualTo(oid);
        assertThat(principal.email()).isEqualTo(email);
        assertThat(principal.role()).isEqualTo(Role.ADMIN);
        assertThat(principal.subscriptionId()).isEqualTo(subscription);
        assertThat(principal.schoolId()).isEqualTo(school);
    }

    @Test
    void principalAlsoRegistersStudents() throws Exception {
        when(service.create(any(), any())).thenReturn(response(StudentStatus.PENDING_LOGIN));

        mvc.perform(post("/sms/student/profile")
                .with(TestTokens.user("PRINCIPAL", subscription, school, UUID.randomUUID(), "p@sms.test"))
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());
    }

    @Test
    void rolesWithoutRegisterStudentAreForbiddenAndTheServiceIsNotCalled() throws Exception {
        for (String role : List.of("TEACHER", "STUDENT")) {
            mvc.perform(post("/sms/student/profile")
                    .with(TestTokens.user(role, subscription, school, UUID.randomUUID(), "x@sms.test"))
                    .contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/sms/student/profile").with(TestTokens.subscriptionAdmin(subscription))
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void anInvalidBodyIsRejectedWithFieldErrorsBeforeTheService() throws Exception {
        mvc.perform(post("/sms/student/profile")
                .with(TestTokens.user("ADMIN", subscription, school, UUID.randomUUID(), "a@sms.test"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"nope\",\"firstName\":\"\",\"lastName\":\"Rao\",\"dateOfBirth\":\"2999-01-01\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", is("Validation failed")))
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.firstName").exists())
                .andExpect(jsonPath("$.errors.dateOfBirth").exists())
                .andExpect(jsonPath("$.errors.lastName").doesNotExist());
        verifyNoInteractions(service);
    }

    @Test
    void aMalformedOrMissingBodyIsABadRequest() throws Exception {
        var admin = TestTokens.user("ADMIN", subscription, school, UUID.randomUUID(), "a@sms.test");

        mvc.perform(post("/sms/student/profile").with(admin).contentType(MediaType.APPLICATION_JSON).content("{oops"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/sms/student/profile").with(admin).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void aDuplicateEmailIsAConflict() throws Exception {
        when(service.create(any(), any())).thenThrow(new DataIntegrityViolationException("uq_student_subscription_email"));

        mvc.perform(post("/sms/student/profile")
                .with(TestTokens.user("ADMIN", subscription, school, UUID.randomUUID(), "a@sms.test"))
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)));
    }

    @Test
    void aMissingSchoolIsReportedByTheServiceAs400() throws Exception {
        when(service.create(any(), any()))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "The X-School-Id header is required to choose a school"));

        mvc.perform(post("/sms/student/profile")
                .with(TestTokens.user("ADMIN", subscription, school, UUID.randomUUID(), "a@sms.test"))
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("X-School-Id")))
                .andExpect(jsonPath("$.path", is("/sms/student/profile")));
    }

    // ---- POST /sms/student/search

    @Test
    void teachersAndManagersSearch() throws Exception {
        when(service.search(any(), any())).thenReturn(PageResponse.of(List.of(response(StudentStatus.ACTIVE)), 0, 10, 1));

        for (String role : List.of("TEACHER", "PRINCIPAL", "ADMIN")) {
            mvc.perform(post("/sms/student/search")
                    .with(TestTokens.user(role, subscription, school, UUID.randomUUID(), "x@sms.test"))
                    .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements", is(1)))
                    .andExpect(jsonPath("$.content[0].firstName", is("Asha")))
                    .andExpect(jsonPath("$.totalPages", is(1)));
        }
        mvc.perform(post("/sms/student/search").with(TestTokens.subscriptionAdmin(subscription))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
    }

    @Test
    void studentsCannotSearch() throws Exception {
        mvc.perform(post("/sms/student/search")
                .with(TestTokens.user("STUDENT", subscription, school, UUID.randomUUID(), "s@sms.test"))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void theSearchFiltersAreBoundAndValidated() throws Exception {
        when(service.search(any(), any())).thenReturn(PageResponse.of(List.of(), 1, 5, 0));
        var teacher = TestTokens.user("TEACHER", subscription, school, UUID.randomUUID(), "t@sms.test");

        mvc.perform(post("/sms/student/search").with(teacher).contentType(MediaType.APPLICATION_JSON)
                .content("{\"pageNo\":1,\"pageSize\":5,\"name\":\"rao\",\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk());
        ArgumentCaptor<SearchStudentRequest> filters = ArgumentCaptor.forClass(SearchStudentRequest.class);
        verify(service).search(any(), filters.capture());
        assertThat(filters.getValue())
                .isEqualTo(new SearchStudentRequest(1, 5, "rao", StudentStatus.ACTIVE));

        mvc.perform(post("/sms/student/search").with(teacher).contentType(MediaType.APPLICATION_JSON)
                .content("{\"pageSize\":500}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.pageSize").exists());
        mvc.perform(post("/sms/student/search").with(teacher).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"RETIRED\"}"))
                .andExpect(status().isBadRequest());
    }

    // ---- GET /sms/student/me

    @Test
    void everyRoleCanReadItsOwnProfile() throws Exception {
        when(service.me(any())).thenReturn(response(StudentStatus.ACTIVE));

        for (String role : List.of("STUDENT", "TEACHER", "ADMIN")) {
            mvc.perform(get("/sms/student/me")
                    .with(TestTokens.user(role, subscription, school, UUID.randomUUID(), "x@sms.test")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("ACTIVE")));
        }
    }

    @Test
    void aMissingProfileIsNotFound() throws Exception {
        when(service.me(any())).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "There is no student profile for this account"));

        mvc.perform(get("/sms/student/me")
                .with(TestTokens.user("STUDENT", subscription, school, UUID.randomUUID(), "s@sms.test")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message", containsString("no student profile")));
    }

    // ---- tokens

    @Test
    void anonymousCallsAreUnauthorized() throws Exception {
        mvc.perform(get("/sms/student/me")).andExpect(status().isUnauthorized());
        mvc.perform(post("/sms/student/search").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/sms/student/profile").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        verify(service, never()).create(any(), any());
    }

    @Test
    void aValidTokenWithoutTheSmsClaimsIsForbiddenWithAClearMessage() throws Exception {
        mvc.perform(get("/sms/student/me")
                .with(TestTokens.token(null, subscription, school, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("No SMS role")));
        mvc.perform(get("/sms/student/me")
                .with(TestTokens.token("STUDENT", null, school, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("sms_subscription")));
        mvc.perform(get("/sms/student/me")
                .with(TestTokens.token("STUDENT", subscription, null, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("sms_school")));
        verifyNoInteractions(service);
    }
}
