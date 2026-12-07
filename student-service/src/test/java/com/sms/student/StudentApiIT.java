package com.sms.student;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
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
class StudentApiIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    MockMvc mvc;

    // Every test uses its own subscription and schools, so the shared database needs no cleanup.
    private final UUID subscription = UUID.randomUUID();
    private final UUID northSchool = UUID.randomUUID();
    private final UUID southSchool = UUID.randomUUID();

    private JwtRequestPostProcessor admin(UUID school) {
        return TestTokens.user("ADMIN", subscription, school, UUID.randomUUID(), "admin@sms.test");
    }

    private JwtRequestPostProcessor teacher(UUID school) {
        return TestTokens.user("TEACHER", subscription, school, UUID.randomUUID(), "teacher@sms.test");
    }

    private ResultActions register(JwtRequestPostProcessor who, String email, String first, String last)
            throws Exception {
        String body = """
                {"email":"%s","firstName":"%s","lastName":"%s","dateOfBirth":"2012-04-09"}"""
                .formatted(email, first, last);
        return mvc.perform(post("/sms/student/profile").with(who).contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions search(JwtRequestPostProcessor who, String body) throws Exception {
        return mvc.perform(post("/sms/student/search").with(who).contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    @Test
    void adminRegistersAStudentInTheirOwnSchool() throws Exception {
        register(admin(northSchool), "Asha@Sms.Test", "Asha", "Rao")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PENDING_LOGIN")))
                .andExpect(jsonPath("$.schoolId", is(northSchool.toString())))
                .andExpect(jsonPath("$.email", is("asha@sms.test")))
                .andExpect(jsonPath("$.userId").doesNotExist());
    }

    @Test
    void invalidRequestIsRejectedWithFieldErrors() throws Exception {
        register(admin(northSchool), "not-an-email", "", "Rao")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.firstName").exists());
    }

    @Test
    void duplicateEmailInTheSameSubscriptionIsAConflict() throws Exception {
        register(admin(northSchool), "dup@sms.test", "A", "One").andExpect(status().isCreated());
        register(admin(southSchool), "dup@sms.test", "B", "Two").andExpect(status().isConflict());
    }

    @Test
    void sameEmailInAnotherSubscriptionIsAllowed() throws Exception {
        register(admin(northSchool), "same@sms.test", "A", "One").andExpect(status().isCreated());
        JwtRequestPostProcessor otherAdmin =
                TestTokens.user("ADMIN", UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "x@sms.test");
        register(otherAdmin, "same@sms.test", "A", "One").andExpect(status().isCreated());
    }

    @Test
    void studentsAndSubscriptionAdminsCannotRegisterStudents() throws Exception {
        register(TestTokens.user("STUDENT", subscription, northSchool, UUID.randomUUID(), "s@sms.test"), "a@sms.test",
                "A", "B").andExpect(status().isForbidden());
        register(TestTokens.subscriptionAdmin(subscription), "b@sms.test", "A", "B").andExpect(status().isForbidden());
    }

    @Test
    void teacherSeesOnlyTheirOwnSchool() throws Exception {
        register(admin(northSchool), "n1@sms.test", "Nina", "North").andExpect(status().isCreated());
        register(admin(southSchool), "s1@sms.test", "Sam", "South").andExpect(status().isCreated());

        search(teacher(northSchool), "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].email", is("n1@sms.test")));
    }

    @Test
    void teacherIgnoresTheSchoolHeader() throws Exception {
        register(admin(southSchool), "s2@sms.test", "Sam", "South").andExpect(status().isCreated());

        mvc.perform(post("/sms/student/search").with(teacher(northSchool)).header("X-School-Id", southSchool.toString())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void subscriptionAdminSeesAllSchoolsOrOneWithTheHeader() throws Exception {
        register(admin(northSchool), "n3@sms.test", "Nina", "North").andExpect(status().isCreated());
        register(admin(southSchool), "s3@sms.test", "Sam", "South").andExpect(status().isCreated());

        search(TestTokens.subscriptionAdmin(subscription), "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)));

        mvc.perform(post("/sms/student/search").with(TestTokens.subscriptionAdmin(subscription))
                .header("X-School-Id", southSchool.toString()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].email", is("s3@sms.test")));
    }

    @Test
    void subscriptionAdminCannotRegisterStudentsEvenWithASchoolHeader() throws Exception {
        // The matrix gives REGISTER_STUDENT to ADMIN and PRINCIPAL only.
        mvc.perform(post("/sms/student/profile").with(TestTokens.subscriptionAdmin(subscription))
                .header("X-School-Id", northSchool.toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"d@sms.test\",\"firstName\":\"A\",\"lastName\":\"B\",\"dateOfBirth\":\"2012-04-09\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void nothingOfAnotherSubscriptionIsVisible() throws Exception {
        register(admin(northSchool), "mine@sms.test", "Mine", "Mine").andExpect(status().isCreated());

        JwtRequestPostProcessor stranger =
                TestTokens.user("ADMIN", UUID.randomUUID(), northSchool, UUID.randomUUID(), "x@other.test");
        search(stranger, "{}").andExpect(status().isOk()).andExpect(jsonPath("$.totalElements", is(0)));
        search(TestTokens.subscriptionAdmin(UUID.randomUUID()), "{}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements", is(0)));
    }

    @Test
    void studentsCannotSearch() throws Exception {
        search(TestTokens.user("STUDENT", subscription, northSchool, UUID.randomUUID(), "s@sms.test"), "{}")
                .andExpect(status().isForbidden());
    }

    @Test
    void searchFiltersByNameAndPages() throws Exception {
        register(admin(northSchool), "p1@sms.test", "Priya", "Iyer").andExpect(status().isCreated());
        register(admin(northSchool), "p2@sms.test", "Pavan", "Joshi").andExpect(status().isCreated());
        register(admin(northSchool), "p3@sms.test", "Zoya", "Khan").andExpect(status().isCreated());

        search(teacher(northSchool), "{\"name\":\"pa\"}")
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].firstName", is("Pavan")));
        search(teacher(northSchool), "{\"pageNo\":0,\"pageSize\":2}")
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalPages", is(2)));
        search(teacher(northSchool), "{\"pageSize\":500}").andExpect(status().isBadRequest());
    }

    @Test
    void firstSignInLinksThePendingProfileByEmail() throws Exception {
        register(admin(northSchool), "link@sms.test", "Lina", "Link").andExpect(status().isCreated());
        UUID oid = UUID.randomUUID();
        JwtRequestPostProcessor student = TestTokens.user("STUDENT", subscription, northSchool, oid, "Link@Sms.Test");

        mvc.perform(get("/sms/student/me").with(student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("ACTIVE")))
                .andExpect(jsonPath("$.userId", is(oid.toString())));
        // second call finds it by user id
        mvc.perform(get("/sms/student/me").with(student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId", is(oid.toString())));
    }

    @Test
    void linkingNeverCrossesSubscriptionsOrSchools() throws Exception {
        register(admin(northSchool), "only@sms.test", "Only", "North").andExpect(status().isCreated());

        // same email, other subscription
        mvc.perform(get("/sms/student/me")
                .with(TestTokens.user("STUDENT", UUID.randomUUID(), northSchool, UUID.randomUUID(), "only@sms.test")))
                .andExpect(status().isNotFound());
        // same subscription, other school
        mvc.perform(get("/sms/student/me")
                .with(TestTokens.user("STUDENT", subscription, southSchool, UUID.randomUUID(), "only@sms.test")))
                .andExpect(status().isNotFound());
    }

    @Test
    void meWithoutAProfileIsNotFound() throws Exception {
        mvc.perform(get("/sms/student/me").with(teacher(northSchool))).andExpect(status().isNotFound());
    }

    @Test
    void tokenWithoutAnSmsRoleOrTenantIsForbiddenWithAClearMessage() throws Exception {
        mvc.perform(get("/sms/student/me")
                .with(TestTokens.token(null, subscription, northSchool, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("No SMS role")));
        mvc.perform(get("/sms/student/me")
                .with(TestTokens.token("TEACHER", null, northSchool, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("sms_subscription")));
        mvc.perform(get("/sms/student/me")
                .with(TestTokens.token("TEACHER", subscription, null, UUID.randomUUID(), "x@sms.test")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("sms_school")));
    }

    @Test
    void openApiDocumentIsPublishedForApimAndDescribesTheApi() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title", is("student-service")))
                .andExpect(jsonPath("$.info.description").value(org.hamcrest.Matchers.containsString("Entra")))
                .andExpect(jsonPath("$.tags[?(@.name=='Students')]").exists())
                .andExpect(jsonPath("$.components.securitySchemes.bearer.scheme", is("bearer")))
                .andExpect(jsonPath("$.security[0].bearer").exists())
                // register
                .andExpect(jsonPath("$.paths['/sms/student/profile'].post.summary", is("Register a student")))
                .andExpect(jsonPath("$.paths['/sms/student/profile'].post.parameters[?(@.name=='X-School-Id' && @.in=='header')]").exists())
                .andExpect(jsonPath("$.paths['/sms/student/profile'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/sms/student/profile'].post.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/sms/student/profile'].post.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/sms/student/profile'].post.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/sms/student/profile'].post.responses['409']").exists())
                // search and me
                .andExpect(jsonPath("$.paths['/sms/student/search'].post.summary", is("Search students")))
                .andExpect(jsonPath("$.paths['/sms/student/search'].post.parameters[?(@.name=='X-School-Id')]").exists())
                .andExpect(jsonPath("$.paths['/sms/student/me'].get.summary", is("My student profile")))
                .andExpect(jsonPath("$.paths['/sms/student/me'].get.responses['404']").exists())
                // the signed-in user is injected, so it must not show up as a parameter
                .andExpect(jsonPath("$.paths['/sms/student/search'].post.parameters[?(@.name=='principal')]").doesNotExist())
                .andExpect(jsonPath("$.paths['/sms/student/me'].get.parameters").doesNotExist())
                // schemas carry descriptions and examples
                .andExpect(jsonPath("$.components.schemas.CreateStudentRequest.properties.email.example", is("asha.rao@greenwood.edu")))
                .andExpect(jsonPath("$.components.schemas.CreateStudentRequest.description").exists())
                .andExpect(jsonPath("$.components.schemas.SearchStudentRequest.properties.pageSize.maximum", is(100)))
                .andExpect(jsonPath("$.components.schemas.StudentResponse.properties.status.description").exists())
                .andExpect(jsonPath("$.components.schemas.ApiError").exists());
    }

    @Test
    void swaggerUiIsServed() throws Exception {
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
    }

    @Test
    void anonymousRequestsAreUnauthorizedButHealthIsOpen() throws Exception {
        mvc.perform(get("/sms/student/me")).andExpect(status().isUnauthorized());
        mvc.perform(post("/sms/student/search").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
