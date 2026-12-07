package com.sms.staff.school;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.sms.common.security.SmsSecurityAutoConfiguration;
import com.sms.common.web.SmsWebAutoConfiguration;
import com.sms.staff.TestTokens;

@WebMvcTest(SchoolController.class)
@ImportAutoConfiguration({ SmsSecurityAutoConfiguration.class, SmsWebAutoConfiguration.class })
class SchoolControllerTest {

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
    SchoolRepository repository;

    @MockitoBean
    JwtDecoder jwtDecoder;

    private static School school(UUID id, String code, String name) {
        School school = mock(School.class);
        when(school.getId()).thenReturn(id);
        when(school.getCode()).thenReturn(code);
        when(school.getName()).thenReturn(name);
        return school;
    }

    @Test
    void anySignedInUserListsTheSchoolsAsIdCodeAndName() throws Exception {
        UUID south = UUID.randomUUID();
        // build the mocks first: a mock cannot be created inside another when(...)
        School northSchool = school(school, "NORTH", "Greenwood North");
        School southSchool = school(south, "SOUTH", "Greenwood South");
        when(repository.findByActiveTrueOrderByName()).thenReturn(List.of(northSchool, southSchool));

        for (String role : List.of("STUDENT", "TEACHER", "ADMIN")) {
            mvc.perform(get("/sms/schools")
                    .with(TestTokens.user(role, subscription, school, UUID.randomUUID(), "x@sms.test")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[0].id", is(school.toString())))
                    .andExpect(jsonPath("$[0].code", is("NORTH")))
                    .andExpect(jsonPath("$[1].name", is("Greenwood South")));
        }
        mvc.perform(get("/sms/schools").with(TestTokens.subscriptionAdmin(subscription)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void noSchoolsIsAnEmptyList() throws Exception {
        when(repository.findByActiveTrueOrderByName()).thenReturn(List.of());

        mvc.perform(get("/sms/schools").with(TestTokens.subscriptionAdmin(subscription)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void anonymousCallsAreUnauthorized() throws Exception {
        mvc.perform(get("/sms/schools")).andExpect(status().isUnauthorized());
        verifyNoInteractions(repository);
    }

    @Test
    void aTokenWithoutTheSmsClaimsIsForbidden() throws Exception {
        mvc.perform(get("/sms/schools")
                .with(TestTokens.token(null, subscription, school, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/sms/schools")
                .with(TestTokens.token("TEACHER", null, school, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(repository);
    }
}
