package com.sms.student.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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

import com.sms.common.security.Role;
import com.sms.common.security.SmsPrincipal;
import com.sms.common.tenancy.SchoolScope;
import com.sms.common.web.ApiException;
import com.sms.common.web.PageResponse;

@ExtendWith(MockitoExtension.class)
class StudentServiceTest {

    private static final UUID SUBSCRIPTION = UUID.randomUUID();
    private static final UUID SCHOOL = UUID.randomUUID();
    private static final UUID OTHER_SCHOOL = UUID.randomUUID();

    @Mock
    StudentProfileRepository repository;

    @Mock
    SchoolScope schoolScope;

    @InjectMocks
    StudentService service;

    private final SmsPrincipal admin =
            new SmsPrincipal(UUID.randomUUID(), "admin@sms.test", "Admin", Role.ADMIN, SUBSCRIPTION, SCHOOL);
    private final SmsPrincipal student =
            new SmsPrincipal(UUID.randomUUID(), "asha@sms.test", "Asha", Role.STUDENT, SUBSCRIPTION, SCHOOL);

    private StudentProfile pending(UUID school, String email) {
        return new StudentProfile(school, email, "Asha", "Rao", LocalDate.of(2012, 4, 9), admin.userId());
    }

    // ---- create

    @Test
    void createStoresATrimmedLowerCaseProfileInTheCallersSchool() {
        when(schoolScope.requireSchoolId(admin)).thenReturn(SCHOOL);
        when(repository.saveAndFlush(any(StudentProfile.class))).thenAnswer(call -> call.getArgument(0));

        StudentResponse response = service.create(admin,
                new CreateStudentRequest("  Asha.Rao@Greenwood.EDU ", " Asha ", " Rao ", LocalDate.of(2012, 4, 9)));

        ArgumentCaptor<StudentProfile> saved = ArgumentCaptor.forClass(StudentProfile.class);
        verify(repository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("asha.rao@greenwood.edu");
        assertThat(saved.getValue().getFirstName()).isEqualTo("Asha");
        assertThat(saved.getValue().getLastName()).isEqualTo("Rao");
        assertThat(saved.getValue().getSchoolId()).isEqualTo(SCHOOL);
        assertThat(saved.getValue().getCreatedBy()).isEqualTo(admin.userId());
        assertThat(saved.getValue().getUserId()).isNull();
        assertThat(saved.getValue().getStatus()).isEqualTo(StudentStatus.PENDING_LOGIN);

        assertThat(response.status()).isEqualTo(StudentStatus.PENDING_LOGIN);
        assertThat(response.schoolId()).isEqualTo(SCHOOL);
        assertThat(response.email()).isEqualTo("asha.rao@greenwood.edu");
        assertThat(response.userId()).isNull();
    }

    @Test
    void createNeverSavesWhenNoSchoolCanBeChosen() {
        when(schoolScope.requireSchoolId(admin))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "The X-School-Id header is required"));

        assertThatThrownBy(() -> service.create(admin,
                new CreateStudentRequest("a@sms.test", "A", "B", LocalDate.of(2012, 4, 9))))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verify(repository, never()).saveAndFlush(any());
    }

    // ---- search

    @Test
    @SuppressWarnings("unchecked")
    void searchDefaultsToTheFirstTenSortedByName() {
        when(schoolScope.schoolId(admin)).thenReturn(Optional.of(SCHOOL));
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(pending(SCHOOL, "asha@sms.test")), PageRequest.of(0, 10), 25));

        PageResponse<StudentResponse> page = service.search(admin, new SearchStudentRequest(null, null, null, null));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(10);
        assertThat(pageable.getValue().getSort().stream().map(order -> order.getProperty()))
                .containsExactly("lastName", "firstName", "id");

        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).email()).isEqualTo("asha@sms.test");
        assertThat(page.pageNo()).isZero();
        assertThat(page.pageSize()).isEqualTo(10);
        assertThat(page.totalElements()).isEqualTo(25);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchUsesTheRequestedPage() {
        when(schoolScope.schoolId(admin)).thenReturn(Optional.empty());
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(2, 5), 11));

        PageResponse<StudentResponse> page =
                service.search(admin, new SearchStudentRequest(2, 5, "rao", StudentStatus.ACTIVE));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
        assertThat(page.content()).isEmpty();
        assertThat(page.pageNo()).isEqualTo(2);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    // ---- me

    @Test
    void meReturnsTheProfileAlreadyLinkedToTheUser() {
        StudentProfile linked = pending(SCHOOL, "asha@sms.test");
        linked.linkTo(student.userId());
        when(repository.findByUserId(student.userId())).thenReturn(Optional.of(linked));

        StudentResponse response = service.me(student);

        assertThat(response.userId()).isEqualTo(student.userId());
        assertThat(response.status()).isEqualTo(StudentStatus.ACTIVE);
        verify(repository, never()).findFirstByEmailAndUserIdIsNull(any());
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void meLinksThePendingProfileWithTheSameEmailOnTheFirstCall() {
        StudentProfile waiting = pending(SCHOOL, "asha@sms.test");
        when(repository.findByUserId(student.userId())).thenReturn(Optional.empty());
        when(repository.findFirstByEmailAndUserIdIsNull("asha@sms.test")).thenReturn(Optional.of(waiting));
        when(repository.saveAndFlush(waiting)).thenReturn(waiting);

        StudentResponse response = service.me(student);

        assertThat(response.userId()).isEqualTo(student.userId());
        assertThat(response.status()).isEqualTo(StudentStatus.ACTIVE);
        assertThat(waiting.getUserId()).isEqualTo(student.userId());
        verify(repository).saveAndFlush(waiting);
    }

    @Test
    void meDoesNotLinkAProfileOfAnotherSchool() {
        when(repository.findByUserId(student.userId())).thenReturn(Optional.empty());
        when(repository.findFirstByEmailAndUserIdIsNull("asha@sms.test"))
                .thenReturn(Optional.of(pending(OTHER_SCHOOL, "asha@sms.test")));

        assertThatThrownBy(() -> service.me(student)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void meIsNotFoundWhenNothingIsWaiting() {
        when(repository.findByUserId(student.userId())).thenReturn(Optional.empty());
        when(repository.findFirstByEmailAndUserIdIsNull("asha@sms.test")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.me(student)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void meIsNotFoundWithoutAnEmailAndNeverLooksByEmail() {
        SmsPrincipal noEmail = new SmsPrincipal(UUID.randomUUID(), null, "X", Role.STUDENT, SUBSCRIPTION, SCHOOL);
        when(repository.findByUserId(noEmail.userId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.me(noEmail)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(repository, never()).findFirstByEmailAndUserIdIsNull(any());
    }

    @Test
    void aSubscriptionAdminHasNoSchoolSoNoProfileIsLinked() {
        SmsPrincipal owner = new SmsPrincipal(UUID.randomUUID(), "owner@sms.test", "O", Role.SUBSCRIPTION_ADMIN,
                SUBSCRIPTION, null);
        when(repository.findByUserId(owner.userId())).thenReturn(Optional.empty());
        when(repository.findFirstByEmailAndUserIdIsNull("owner@sms.test"))
                .thenReturn(Optional.of(pending(SCHOOL, "owner@sms.test")));

        assertThatThrownBy(() -> service.me(owner)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void theSchoolScopeIsNotUsedForMe() {
        StudentProfile linked = pending(SCHOOL, "asha@sms.test");
        linked.linkTo(student.userId());
        when(repository.findByUserId(student.userId())).thenReturn(Optional.of(linked));

        service.me(student);

        verifyNoInteractions(schoolScope);
    }
}
