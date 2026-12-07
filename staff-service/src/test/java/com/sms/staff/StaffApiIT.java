package com.sms.staff;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * End-to-end through the real security chain, Hibernate tenant filter and PostgreSQL.
 * Skipped automatically when Docker is not available.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class StaffApiIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    // Every test uses its own subscriptions and schools, so the shared database needs no cleanup.
    private final UUID subscription = UUID.randomUUID();
    private final UUID otherSubscription = UUID.randomUUID();
    private final UUID northSchool = UUID.randomUUID();
    private final UUID southSchool = UUID.randomUUID();
    private final UUID foreignSchool = UUID.randomUUID();

    @BeforeEach
    void seedSchools() {
        insertSchool(northSchool, subscription, "NORTH", "Greenwood North");
        insertSchool(southSchool, subscription, "SOUTH", "Greenwood South");
        insertSchool(foreignSchool, otherSubscription, "OTHER", "Riverside");
    }

    private void insertSchool(UUID id, UUID subscriptionId, String code, String name) {
        jdbc.update("INSERT INTO schools (id, subscription_id, code, name, active) VALUES (?, ?, ?, ?, TRUE)", id,
                subscriptionId, code, name);
    }

    private JwtRequestPostProcessor as(String role, UUID school) {
        return TestTokens.user(role, subscription, school, UUID.randomUUID(), role.toLowerCase() + "@sms.test");
    }

    private ResultActions register(JwtRequestPostProcessor who, String email, String role) throws Exception {
        return register(who, email, role, null);
    }

    private ResultActions register(JwtRequestPostProcessor who, String email, String role, UUID headerSchool)
            throws Exception {
        String body = """
                {"email":"%s","firstName":"Test","lastName":"Person","role":"%s","designation":"Maths"}"""
                .formatted(email, role);
        var request = post("/sms/staff/profile").with(who).contentType(MediaType.APPLICATION_JSON).content(body);
        if (headerSchool != null) {
            request.header("X-School-Id", headerSchool.toString());
        }
        return mvc.perform(request);
    }

    private ResultActions search(JwtRequestPostProcessor who, String body, UUID headerSchool) throws Exception {
        var request = post("/sms/staff/search").with(who).contentType(MediaType.APPLICATION_JSON).content(body);
        if (headerSchool != null) {
            request.header("X-School-Id", headerSchool.toString());
        }
        return mvc.perform(request);
    }

    @Test
    void adminRegistersAnyStaffRoleInTheirOwnSchool() throws Exception {
        register(as("ADMIN", northSchool), "t1@sms.test", "TEACHER")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PENDING_LOGIN")))
                .andExpect(jsonPath("$.role", is("TEACHER")))
                .andExpect(jsonPath("$.schoolId", is(northSchool.toString())))
                .andExpect(jsonPath("$.designation", is("Maths")));
        register(as("ADMIN", northSchool), "p1@sms.test", "PRINCIPAL").andExpect(status().isCreated());
        register(as("ADMIN", northSchool), "a1@sms.test", "ADMIN").andExpect(status().isCreated());
    }

    @Test
    void principalCanOnlyRegisterTeachers() throws Exception {
        register(as("PRINCIPAL", northSchool), "t2@sms.test", "TEACHER").andExpect(status().isCreated());
        register(as("PRINCIPAL", northSchool), "p2@sms.test", "PRINCIPAL").andExpect(status().isForbidden());
        register(as("PRINCIPAL", northSchool), "a2@sms.test", "ADMIN").andExpect(status().isForbidden());
    }

    @Test
    void teachersAndStudentsCannotRegisterStaff() throws Exception {
        register(as("TEACHER", northSchool), "t3@sms.test", "TEACHER").andExpect(status().isForbidden());
        register(as("STUDENT", northSchool), "t4@sms.test", "TEACHER").andExpect(status().isForbidden());
    }

    @Test
    void subscriptionAdminRegistersAnAdminForASchoolOfTheirSubscription() throws Exception {
        JwtRequestPostProcessor owner = TestTokens.subscriptionAdmin(subscription);

        register(owner, "a3@sms.test", "ADMIN", southSchool)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.schoolId", is(southSchool.toString())));
        // needs the header
        register(owner, "a4@sms.test", "ADMIN").andExpect(status().isBadRequest());
        // only admins, not other roles
        register(owner, "t5@sms.test", "TEACHER", southSchool).andExpect(status().isForbidden());
    }

    @Test
    void aSchoolOfAnotherSubscriptionIsRefused() throws Exception {
        JwtRequestPostProcessor owner = TestTokens.subscriptionAdmin(subscription);

        register(owner, "a5@sms.test", "ADMIN", foreignSchool).andExpect(status().isForbidden());
        register(owner, "a6@sms.test", "ADMIN", UUID.randomUUID()).andExpect(status().isForbidden());
        search(owner, "{}", foreignSchool).andExpect(status().isForbidden());
    }

    @Test
    void duplicateEmailInTheSameSubscriptionIsAConflict() throws Exception {
        register(as("ADMIN", northSchool), "dup@sms.test", "TEACHER").andExpect(status().isCreated());
        register(as("ADMIN", southSchool), "dup@sms.test", "TEACHER").andExpect(status().isConflict());
    }

    @Test
    void invalidRequestIsRejectedWithFieldErrors() throws Exception {
        mvc.perform(post("/sms/staff/profile").with(as("ADMIN", northSchool)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"bad\",\"firstName\":\"\",\"lastName\":\"X\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.role").exists());
    }

    @Test
    void onlyManagementCanSearchStaff() throws Exception {
        search(as("TEACHER", northSchool), "{}", null).andExpect(status().isForbidden());
        search(as("STUDENT", northSchool), "{}", null).andExpect(status().isForbidden());
        search(as("PRINCIPAL", northSchool), "{}", null).andExpect(status().isOk());
    }

    @Test
    void searchIsLimitedToTheSchoolAndFiltersByRole() throws Exception {
        register(as("ADMIN", northSchool), "n-t@sms.test", "TEACHER").andExpect(status().isCreated());
        register(as("ADMIN", northSchool), "n-p@sms.test", "PRINCIPAL").andExpect(status().isCreated());
        register(as("ADMIN", southSchool), "s-t@sms.test", "TEACHER").andExpect(status().isCreated());

        search(as("ADMIN", northSchool), "{}", null).andExpect(jsonPath("$.totalElements", is(2)));
        search(as("ADMIN", northSchool), "{\"role\":\"TEACHER\"}", null)
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].email", is("n-t@sms.test")));
        search(as("ADMIN", northSchool), "{}", southSchool).andExpect(jsonPath("$.totalElements", is(2)));
    }

    @Test
    void subscriptionAdminSeesAllSchoolsOrOneWithTheHeader() throws Exception {
        register(as("ADMIN", northSchool), "n2-t@sms.test", "TEACHER").andExpect(status().isCreated());
        register(as("ADMIN", southSchool), "s2-t@sms.test", "TEACHER").andExpect(status().isCreated());
        JwtRequestPostProcessor owner = TestTokens.subscriptionAdmin(subscription);

        search(owner, "{}", null).andExpect(jsonPath("$.totalElements", is(2)));
        search(owner, "{}", southSchool)
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].email", is("s2-t@sms.test")));
    }

    @Test
    void nothingOfAnotherSubscriptionIsVisible() throws Exception {
        register(as("ADMIN", northSchool), "mine@sms.test", "TEACHER").andExpect(status().isCreated());

        JwtRequestPostProcessor stranger =
                TestTokens.user("ADMIN", otherSubscription, northSchool, UUID.randomUUID(), "x@other.test");
        search(stranger, "{}", null).andExpect(jsonPath("$.totalElements", is(0)));
        search(TestTokens.subscriptionAdmin(otherSubscription), "{}", null)
                .andExpect(jsonPath("$.totalElements", is(0)));
    }

    @Test
    void firstSignInLinksThePendingProfileByEmail() throws Exception {
        register(as("ADMIN", northSchool), "link@sms.test", "TEACHER").andExpect(status().isCreated());
        UUID oid = UUID.randomUUID();
        JwtRequestPostProcessor teacher = TestTokens.user("TEACHER", subscription, northSchool, oid, "Link@Sms.Test");

        mvc.perform(get("/sms/staff/me").with(teacher))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("ACTIVE")))
                .andExpect(jsonPath("$.userId", is(oid.toString())));
        mvc.perform(get("/sms/staff/me").with(teacher))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId", is(oid.toString())));
    }

    @Test
    void linkingNeverCrossesSubscriptionsOrSchools() throws Exception {
        register(as("ADMIN", northSchool), "only@sms.test", "TEACHER").andExpect(status().isCreated());

        mvc.perform(get("/sms/staff/me")
                .with(TestTokens.user("TEACHER", otherSubscription, northSchool, UUID.randomUUID(), "only@sms.test")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/sms/staff/me")
                .with(TestTokens.user("TEACHER", subscription, southSchool, UUID.randomUUID(), "only@sms.test")))
                .andExpect(status().isNotFound());
    }

    @Test
    void schoolsListsOnlyTheSubscriptionsActiveSchools() throws Exception {
        jdbc.update("INSERT INTO schools (id, subscription_id, code, name, active) VALUES (?, ?, 'OLD', 'Closed', FALSE)",
                UUID.randomUUID(), subscription);

        mvc.perform(get("/sms/schools").with(TestTokens.subscriptionAdmin(subscription)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name", is("Greenwood North")))
                .andExpect(jsonPath("$[1].name", is("Greenwood South")));
        mvc.perform(get("/sms/schools").with(as("TEACHER", northSchool))).andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(get("/sms/schools").with(TestTokens.subscriptionAdmin(otherSubscription)))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name", is("Riverside")));
    }

    @Test
    void tokenWithoutAnSmsRoleOrTenantIsForbiddenWithAClearMessage() throws Exception {
        mvc.perform(get("/sms/schools")
                .with(TestTokens.token(null, subscription, northSchool, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("No SMS role")));
        mvc.perform(get("/sms/schools")
                .with(TestTokens.token("TEACHER", null, northSchool, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("sms_subscription")));
    }

    @Test
    void openApiDocumentIsPublishedForApimAndDescribesTheApi() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title", is("staff-service")))
                .andExpect(jsonPath("$.info.description").value(org.hamcrest.Matchers.containsString("Entra")))
                .andExpect(jsonPath("$.tags[?(@.name=='Staff')]").exists())
                .andExpect(jsonPath("$.tags[?(@.name=='Schools')]").exists())
                .andExpect(jsonPath("$.components.securitySchemes.bearer.scheme", is("bearer")))
                .andExpect(jsonPath("$.security[0].bearer").exists())
                // register
                .andExpect(jsonPath("$.paths['/sms/staff/profile'].post.summary", is("Register a staff member")))
                .andExpect(jsonPath("$.paths['/sms/staff/profile'].post.parameters[?(@.name=='X-School-Id' && @.in=='header')]").exists())
                .andExpect(jsonPath("$.paths['/sms/staff/profile'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/sms/staff/profile'].post.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/sms/staff/profile'].post.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/sms/staff/profile'].post.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/sms/staff/profile'].post.responses['409']").exists())
                // search, me and schools
                .andExpect(jsonPath("$.paths['/sms/staff/search'].post.summary", is("Search staff")))
                .andExpect(jsonPath("$.paths['/sms/staff/search'].post.parameters[?(@.name=='X-School-Id')]").exists())
                .andExpect(jsonPath("$.paths['/sms/staff/me'].get.summary", is("My staff profile")))
                .andExpect(jsonPath("$.paths['/sms/staff/me'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/sms/schools'].get.summary", is("List schools")))
                .andExpect(jsonPath("$.paths['/sms/schools'].get.tags[0]", is("Schools")))
                // the signed-in user is injected, so it must not show up as a parameter
                .andExpect(jsonPath("$.paths['/sms/staff/search'].post.parameters[?(@.name=='principal')]").doesNotExist())
                .andExpect(jsonPath("$.paths['/sms/staff/me'].get.parameters").doesNotExist())
                // schemas carry descriptions and examples
                .andExpect(jsonPath("$.components.schemas.CreateStaffRequest.properties.email.example", is("anita.sharma@greenwood.edu")))
                .andExpect(jsonPath("$.components.schemas.CreateStaffRequest.properties.role.description").exists())
                .andExpect(jsonPath("$.components.schemas.SearchStaffRequest.properties.pageSize.maximum", is(100)))
                .andExpect(jsonPath("$.components.schemas.SchoolResponse.properties.code.example", is("NORTH")))
                .andExpect(jsonPath("$.components.schemas.ApiError").exists());
    }

    @Test
    void swaggerUiIsServed() throws Exception {
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
    }

    @Test
    void anonymousRequestsAreUnauthorizedButHealthIsOpen() throws Exception {
        mvc.perform(get("/sms/schools")).andExpect(status().isUnauthorized());
        mvc.perform(get("/sms/staff/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
