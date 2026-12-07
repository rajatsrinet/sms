package com.sms.staff.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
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
import org.springframework.security.access.AccessDeniedException;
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
import com.sms.staff.TestTokens;

/**
 * The HTTP layer with the real SMS security chain and error handler, and a mocked service. Needs no
 * database or Docker, so it runs on every build. Who may register which role is decided in
 * {@link StaffService} and tested in {@code StaffServiceTest}.
 */
@WebMvcTest(StaffController.class)
@ImportAutoConfiguration({ SmsSecurityAutoConfiguration.class, SmsWebAutoConfiguration.class })
class StaffControllerTest {

    private static final String BODY = """
            {"email":"anita@sms.test","firstName":"Anita","lastName":"Sharma","role":"TEACHER",
             "designation":"Maths","joiningDate":"2024-06-01"}""";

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
    StaffService service;

    // the resource server needs a decoder; real tokens are not used here
    @MockitoBean
    JwtDecoder jwtDecoder;

    private StaffResponse response(StaffStatus status) {
        return new StaffResponse(UUID.randomUUID(), school, null, "anita@sms.test", "Anita", "Sharma",
                StaffRole.TEACHER, "Maths", LocalDate.of(2024, 6, 1), status, Instant.parse("2026-10-23T10:00:00Z"));
    }

    // ---- POST /sms/staff/profile

    @Test
    void aStaffMemberIsRegisteredAndTheServiceGetsThePrincipalFromTheToken() throws Exception {
        UUID oid = UUID.randomUUID();
        when(service.create(any(), any())).thenReturn(response(StaffStatus.PENDING_LOGIN));

        mvc.perform(post("/sms/staff/profile")
                .with(TestTokens.user("ADMIN", subscription, school, oid, "Admin@Sms.Test"))
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PENDING_LOGIN")))
                .andExpect(jsonPath("$.role", is("TEACHER")))
                .andExpect(jsonPath("$.designation", is("Maths")))
                .andExpect(jsonPath("$.joiningDate", is("2024-06-01")));

        ArgumentCaptor<SmsPrincipal> principal = ArgumentCaptor.forClass(SmsPrincipal.class);
        ArgumentCaptor<CreateStaffRequest> request = ArgumentCaptor.forClass(CreateStaffRequest.class);
        verify(service).create(principal.capture(), request.capture());
        assertThat(principal.getValue().userId()).isEqualTo(oid);
        assertThat(principal.getValue().email()).isEqualTo("admin@sms.test");
        assertThat(principal.getValue().role()).isEqualTo(Role.ADMIN);
        assertThat(principal.getValue().subscriptionId()).isEqualTo(subscription);
        assertThat(principal.getValue().schoolId()).isEqualTo(school);
        assertThat(request.getValue().role()).isEqualTo(StaffRole.TEACHER);
        assertThat(request.getValue().joiningDate()).isEqualTo(LocalDate.of(2024, 6, 1));
    }

    @Test
    void aSubscriptionAdminReachesTheServiceWithoutASchool() throws Exception {
        when(service.create(any(), any())).thenReturn(response(StaffStatus.PENDING_LOGIN));

        mvc.perform(post("/sms/staff/profile").with(TestTokens.subscriptionAdmin(subscription))
                .header("X-School-Id", school.toString())
                .contentType(MediaType.APPLICATION_JSON).content(BODY.replace("TEACHER", "ADMIN")))
                .andExpect(status().isCreated());

        ArgumentCaptor<SmsPrincipal> principal = ArgumentCaptor.forClass(SmsPrincipal.class);
        verify(service).create(principal.capture(), any());
        assertThat(principal.getValue().role()).isEqualTo(Role.SUBSCRIPTION_ADMIN);
        assertThat(principal.getValue().schoolId()).isNull();
    }

    @Test
    void aRoleThePermissionCheckRefusesIsAForbidden() throws Exception {
        when(service.create(any(), any())).thenThrow(new AccessDeniedException("Not allowed to register PRINCIPAL"));

        mvc.perform(post("/sms/staff/profile")
                .with(TestTokens.user("PRINCIPAL", subscription, school, UUID.randomUUID(), "p@sms.test"))
                .contentType(MediaType.APPLICATION_JSON).content(BODY.replace("TEACHER", "PRINCIPAL")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status", is(403)));
    }

    @Test
    void aSchoolOutsideTheSubscriptionIsAForbidden() throws Exception {
        when(service.create(any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "That school is not part of your subscription"));

        mvc.perform(post("/sms/staff/profile").with(TestTokens.subscriptionAdmin(subscription))
                .header("X-School-Id", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(BODY.replace("TEACHER", "ADMIN")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("not part of your subscription")));
    }

    @Test
    void anInvalidBodyIsRejectedWithFieldErrorsBeforeTheService() throws Exception {
        mvc.perform(post("/sms/staff/profile")
                .with(TestTokens.user("ADMIN", subscription, school, UUID.randomUUID(), "a@sms.test"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"nope\",\"firstName\":\"\",\"lastName\":\"Sharma\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", is("Validation failed")))
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.firstName").exists())
                .andExpect(jsonPath("$.errors.role").exists())
                .andExpect(jsonPath("$.errors.lastName").doesNotExist());
        verifyNoInteractions(service);
    }

    @Test
    void anUnknownRoleOrAMalformedBodyIsABadRequest() throws Exception {
        var admin = TestTokens.user("ADMIN", subscription, school, UUID.randomUUID(), "a@sms.test");

        mvc.perform(post("/sms/staff/profile").with(admin).contentType(MediaType.APPLICATION_JSON)
                .content(BODY.replace("TEACHER", "JANITOR")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/sms/staff/profile").with(admin).contentType(MediaType.APPLICATION_JSON).content("{oops"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void aDuplicateEmailIsAConflict() throws Exception {
        when(service.create(any(), any())).thenThrow(new DataIntegrityViolationException("uq_staff_subscription_email"));

        mvc.perform(post("/sms/staff/profile")
                .with(TestTokens.user("ADMIN", subscription, school, UUID.randomUUID(), "a@sms.test"))
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)));
    }

    // ---- POST /sms/staff/search

    @Test
    void managersSearch() throws Exception {
        when(service.search(any(), any())).thenReturn(PageResponse.of(List.of(response(StaffStatus.ACTIVE)), 0, 10, 1));

        for (String role : List.of("PRINCIPAL", "ADMIN")) {
            mvc.perform(post("/sms/staff/search")
                    .with(TestTokens.user(role, subscription, school, UUID.randomUUID(), "x@sms.test"))
                    .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements", is(1)))
                    .andExpect(jsonPath("$.content[0].role", is("TEACHER")));
        }
        mvc.perform(post("/sms/staff/search").with(TestTokens.subscriptionAdmin(subscription))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
    }

    @Test
    void teachersAndStudentsCannotSearchStaff() throws Exception {
        for (String role : List.of("TEACHER", "STUDENT")) {
            mvc.perform(post("/sms/staff/search")
                    .with(TestTokens.user(role, subscription, school, UUID.randomUUID(), "x@sms.test"))
                    .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test
    void theSearchFiltersAreBoundAndValidated() throws Exception {
        when(service.search(any(), any())).thenReturn(PageResponse.of(List.of(), 1, 5, 0));
        var admin = TestTokens.user("ADMIN", subscription, school, UUID.randomUUID(), "a@sms.test");

        mvc.perform(post("/sms/staff/search").with(admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"pageNo\":1,\"pageSize\":5,\"name\":\"sharma\",\"role\":\"TEACHER\",\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk());
        ArgumentCaptor<SearchStaffRequest> filters = ArgumentCaptor.forClass(SearchStaffRequest.class);
        verify(service).search(any(), filters.capture());
        assertThat(filters.getValue())
                .isEqualTo(new SearchStaffRequest(1, 5, "sharma", StaffRole.TEACHER, StaffStatus.ACTIVE));

        mvc.perform(post("/sms/staff/search").with(admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"pageSize\":500}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.pageSize").exists());
    }

    // ---- GET /sms/staff/me

    @Test
    void everyRoleCanAskForItsOwnProfile() throws Exception {
        when(service.me(any())).thenReturn(response(StaffStatus.ACTIVE));

        for (String role : List.of("TEACHER", "PRINCIPAL", "ADMIN")) {
            mvc.perform(get("/sms/staff/me")
                    .with(TestTokens.user(role, subscription, school, UUID.randomUUID(), "x@sms.test")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("ACTIVE")));
        }
    }

    @Test
    void aMissingProfileIsNotFound() throws Exception {
        when(service.me(any())).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "There is no staff profile for this account"));

        mvc.perform(get("/sms/staff/me").with(TestTokens.subscriptionAdmin(subscription)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message", containsString("no staff profile")));
    }

    // ---- tokens

    @Test
    void anonymousCallsAreUnauthorized() throws Exception {
        mvc.perform(get("/sms/staff/me")).andExpect(status().isUnauthorized());
        mvc.perform(post("/sms/staff/search").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/sms/staff/profile").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void aValidTokenWithoutTheSmsClaimsIsForbiddenWithAClearMessage() throws Exception {
        mvc.perform(get("/sms/staff/me")
                .with(TestTokens.token(null, subscription, school, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("No SMS role")));
        mvc.perform(get("/sms/staff/me")
                .with(TestTokens.token("TEACHER", null, school, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("sms_subscription")));
        mvc.perform(get("/sms/staff/me")
                .with(TestTokens.token("TEACHER", subscription, null, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("sms_school")));
        verifyNoInteractions(service);
    }
}
