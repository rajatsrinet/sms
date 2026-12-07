package com.sms.staff.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;

import com.sms.common.security.Role;
import com.sms.common.security.SmsPrincipal;
import com.sms.common.tenancy.SchoolScope;
import com.sms.common.web.ApiException;
import com.sms.common.web.PageResponse;
import com.sms.staff.school.School;
import com.sms.staff.school.SchoolRepository;

@ExtendWith(MockitoExtension.class)
class StaffServiceTest {

    private static final UUID SUBSCRIPTION = UUID.randomUUID();
    private static final UUID SCHOOL = UUID.randomUUID();
    private static final UUID OTHER_SCHOOL = UUID.randomUUID();

    @Mock
    StaffProfileRepository repository;

    @Mock
    SchoolRepository schools;

    @Mock
    SchoolScope schoolScope;

    @InjectMocks
    StaffService service;

    private SmsPrincipal principal(Role role, UUID school) {
        return new SmsPrincipal(UUID.randomUUID(), role.name().toLowerCase() + "@sms.test", role.name(), role,
                SUBSCRIPTION, school);
    }

    private final SmsPrincipal admin = principal(Role.ADMIN, SCHOOL);
    private final SmsPrincipal principalUser = principal(Role.PRINCIPAL, SCHOOL);
    private final SmsPrincipal teacher = principal(Role.TEACHER, SCHOOL);
    private final SmsPrincipal owner = principal(Role.SUBSCRIPTION_ADMIN, null);

    private static CreateStaffRequest request(StaffRole role) {
        return new CreateStaffRequest(" Anita.Sharma@Greenwood.EDU ", " Anita ", " Sharma ", role, "  Maths ",
                LocalDate.of(2024, 6, 1));
    }

    private static School school(boolean active) {
        School school = mock(School.class);
        when(school.isActive()).thenReturn(active);
        return school;
    }

    private StaffProfile pending(UUID school, String email, StaffRole role) {
        return new StaffProfile(school, email, "Anita", "Sharma", role, "Maths", LocalDate.of(2024, 6, 1),
                admin.userId());
    }

    // ---- create: who may register which role

    @Test
    void adminRegistersEveryStaffRole() {
        when(schoolScope.requireSchoolId(admin)).thenReturn(SCHOOL);
        when(schoolScope.isFromHeader(admin)).thenReturn(false);
        when(repository.saveAndFlush(any(StaffProfile.class))).thenAnswer(call -> call.getArgument(0));

        for (StaffRole role : StaffRole.values()) {
            assertThat(service.create(admin, request(role)).role()).isEqualTo(role);
        }
    }

    @Test
    void principalRegistersOnlyTeachers() {
        when(schoolScope.requireSchoolId(principalUser)).thenReturn(SCHOOL);
        when(schoolScope.isFromHeader(principalUser)).thenReturn(false);
        when(repository.saveAndFlush(any(StaffProfile.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(service.create(principalUser, request(StaffRole.TEACHER)).role()).isEqualTo(StaffRole.TEACHER);

        assertThatThrownBy(() -> service.create(principalUser, request(StaffRole.PRINCIPAL)))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.create(principalUser, request(StaffRole.ADMIN)))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void teachersAndStudentsRegisterNobodyAndNothingIsLookedUp() {
        SmsPrincipal student = principal(Role.STUDENT, SCHOOL);
        for (SmsPrincipal caller : List.of(teacher, student)) {
            for (StaffRole role : StaffRole.values()) {
                assertThatThrownBy(() -> service.create(caller, request(role)))
                        .isInstanceOf(AccessDeniedException.class);
            }
        }
        verifyNoInteractions(repository, schools, schoolScope);
    }

    @Test
    void subscriptionAdminRegistersOnlyAdmins() {
        when(schoolScope.requireSchoolId(owner)).thenReturn(SCHOOL);
        when(schoolScope.isFromHeader(owner)).thenReturn(true);
        School open = school(true);
        when(schools.findById(SCHOOL)).thenReturn(Optional.of(open));
        when(repository.saveAndFlush(any(StaffProfile.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(service.create(owner, request(StaffRole.ADMIN)).role()).isEqualTo(StaffRole.ADMIN);
        assertThatThrownBy(() -> service.create(owner, request(StaffRole.TEACHER)))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.create(owner, request(StaffRole.PRINCIPAL)))
                .isInstanceOf(AccessDeniedException.class);
    }

    // ---- create: what is stored

    @Test
    void createStoresATrimmedLowerCaseProfileInTheCallersSchool() {
        when(schoolScope.requireSchoolId(admin)).thenReturn(SCHOOL);
        when(schoolScope.isFromHeader(admin)).thenReturn(false);
        when(repository.saveAndFlush(any(StaffProfile.class))).thenAnswer(call -> call.getArgument(0));

        StaffResponse response = service.create(admin, request(StaffRole.TEACHER));

        ArgumentCaptor<StaffProfile> saved = ArgumentCaptor.forClass(StaffProfile.class);
        verify(repository).saveAndFlush(saved.capture());
        StaffProfile profile = saved.getValue();
        assertThat(profile.getEmail()).isEqualTo("anita.sharma@greenwood.edu");
        assertThat(profile.getFirstName()).isEqualTo("Anita");
        assertThat(profile.getLastName()).isEqualTo("Sharma");
        assertThat(profile.getDesignation()).isEqualTo("Maths");
        assertThat(profile.getJoiningDate()).isEqualTo(LocalDate.of(2024, 6, 1));
        assertThat(profile.getRole()).isEqualTo(StaffRole.TEACHER);
        assertThat(profile.getSchoolId()).isEqualTo(SCHOOL);
        assertThat(profile.getCreatedBy()).isEqualTo(admin.userId());
        assertThat(profile.getStatus()).isEqualTo(StaffStatus.PENDING_LOGIN);
        assertThat(profile.getUserId()).isNull();

        assertThat(response.status()).isEqualTo(StaffStatus.PENDING_LOGIN);
        assertThat(response.email()).isEqualTo("anita.sharma@greenwood.edu");
        verify(schools, never()).findById(any());
    }

    @Test
    void aBlankDesignationIsStoredAsNothing() {
        when(schoolScope.requireSchoolId(admin)).thenReturn(SCHOOL);
        when(schoolScope.isFromHeader(admin)).thenReturn(false);
        when(repository.saveAndFlush(any(StaffProfile.class))).thenAnswer(call -> call.getArgument(0));

        StaffResponse withBlank = service.create(admin,
                new CreateStaffRequest("a@sms.test", "A", "B", StaffRole.TEACHER, "   ", null));
        StaffResponse withNull = service.create(admin,
                new CreateStaffRequest("b@sms.test", "A", "B", StaffRole.TEACHER, null, null));

        assertThat(withBlank.designation()).isNull();
        assertThat(withNull.designation()).isNull();
        assertThat(withBlank.joiningDate()).isNull();
    }

    // ---- create: the school of a subscription admin

    @Test
    void aSchoolOfAnotherSubscriptionIsRefusedAndNothingIsSaved() {
        when(schoolScope.requireSchoolId(owner)).thenReturn(OTHER_SCHOOL);
        when(schoolScope.isFromHeader(owner)).thenReturn(true);
        // Hibernate's tenant filter hides schools of other subscriptions, so the lookup finds nothing
        when(schools.findById(OTHER_SCHOOL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(owner, request(StaffRole.ADMIN)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.getMessage()).contains("not part of your subscription");
                });
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void anInactiveSchoolIsRefused() {
        when(schoolScope.requireSchoolId(owner)).thenReturn(SCHOOL);
        when(schoolScope.isFromHeader(owner)).thenReturn(true);
        School closed = school(false);
        when(schools.findById(SCHOOL)).thenReturn(Optional.of(closed));

        assertThatThrownBy(() -> service.create(owner, request(StaffRole.ADMIN)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void aMissingSchoolHeaderIsABadRequest() {
        when(schoolScope.requireSchoolId(owner))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "The X-School-Id header is required"));

        assertThatThrownBy(() -> service.create(owner, request(StaffRole.ADMIN)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verify(repository, never()).saveAndFlush(any());
    }

    // ---- search

    @Test
    @SuppressWarnings("unchecked")
    void searchDefaultsToTheFirstTenSortedByName() {
        when(schoolScope.schoolId(admin)).thenReturn(Optional.of(SCHOOL));
        when(schoolScope.isFromHeader(admin)).thenReturn(false);
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(pending(SCHOOL, "anita@sms.test", StaffRole.TEACHER)),
                        PageRequest.of(0, 10), 25));

        PageResponse<StaffResponse> page = service.search(admin, new SearchStaffRequest(null, null, null, null, null));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(10);
        assertThat(pageable.getValue().getSort().stream().map(order -> order.getProperty()))
                .containsExactly("lastName", "firstName", "id");
        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).role()).isEqualTo(StaffRole.TEACHER);
        assertThat(page.totalElements()).isEqualTo(25);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchUsesTheRequestedPageAndFilters() {
        when(schoolScope.schoolId(admin)).thenReturn(Optional.empty());
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(1, 5), 6));

        PageResponse<StaffResponse> page = service.search(admin,
                new SearchStaffRequest(1, 5, "sharma", StaffRole.TEACHER, StaffStatus.ACTIVE));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
        assertThat(page.pageNo()).isEqualTo(1);
        assertThat(page.totalPages()).isEqualTo(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchByASubscriptionAdminChecksTheSchoolFromTheHeader() {
        when(schoolScope.schoolId(owner)).thenReturn(Optional.of(OTHER_SCHOOL));
        when(schoolScope.isFromHeader(owner)).thenReturn(true);
        when(schools.findById(OTHER_SCHOOL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.search(owner, new SearchStaffRequest(null, null, null, null, null)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(repository, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchByASubscriptionAdminWithoutAHeaderCoversAllSchoolsWithoutALookup() {
        when(schoolScope.schoolId(owner)).thenReturn(Optional.empty());
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 10), 0));

        PageResponse<StaffResponse> page = service.search(owner, new SearchStaffRequest(null, null, null, null, null));

        assertThat(page.content()).isEmpty();
        assertThat(page.totalPages()).isZero();
        verify(schools, never()).findById(any());
    }

    // ---- me

    @Test
    void meReturnsTheProfileAlreadyLinkedToTheUser() {
        StaffProfile linked = pending(SCHOOL, "teacher@sms.test", StaffRole.TEACHER);
        linked.linkTo(teacher.userId());
        when(repository.findByUserId(teacher.userId())).thenReturn(Optional.of(linked));

        StaffResponse response = service.me(teacher);

        assertThat(response.userId()).isEqualTo(teacher.userId());
        assertThat(response.status()).isEqualTo(StaffStatus.ACTIVE);
        verify(repository, never()).findFirstByEmailAndUserIdIsNull(any());
    }

    @Test
    void meLinksThePendingProfileWithTheSameEmailOnTheFirstCall() {
        StaffProfile waiting = pending(SCHOOL, "teacher@sms.test", StaffRole.TEACHER);
        when(repository.findByUserId(teacher.userId())).thenReturn(Optional.empty());
        when(repository.findFirstByEmailAndUserIdIsNull("teacher@sms.test")).thenReturn(Optional.of(waiting));
        when(repository.saveAndFlush(waiting)).thenReturn(waiting);

        StaffResponse response = service.me(teacher);

        assertThat(response.userId()).isEqualTo(teacher.userId());
        assertThat(response.status()).isEqualTo(StaffStatus.ACTIVE);
        verify(repository).saveAndFlush(waiting);
    }

    @Test
    void meDoesNotLinkAProfileOfAnotherSchool() {
        when(repository.findByUserId(teacher.userId())).thenReturn(Optional.empty());
        when(repository.findFirstByEmailAndUserIdIsNull("teacher@sms.test"))
                .thenReturn(Optional.of(pending(OTHER_SCHOOL, "teacher@sms.test", StaffRole.TEACHER)));

        assertThatThrownBy(() -> service.me(teacher)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void meIsNotFoundForASubscriptionAdminWhoHasNoStaffProfile() {
        when(repository.findByUserId(owner.userId())).thenReturn(Optional.empty());
        when(repository.findFirstByEmailAndUserIdIsNull("subscription_admin@sms.test")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.me(owner)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void meIsNotFoundWithoutAnEmailAndNeverLooksByEmail() {
        SmsPrincipal noEmail = new SmsPrincipal(UUID.randomUUID(), null, "X", Role.TEACHER, SUBSCRIPTION, SCHOOL);
        when(repository.findByUserId(noEmail.userId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.me(noEmail)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(repository, never()).findFirstByEmailAndUserIdIsNull(any());
    }
}
