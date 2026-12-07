package com.sms.student.profile;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sms.common.security.SmsPrincipal;
import com.sms.common.tenancy.SchoolScope;
import com.sms.common.web.ApiException;
import com.sms.common.web.PageResponse;

import jakarta.persistence.criteria.Predicate;

/**
 * Subscription isolation is done by Hibernate (the tenant filter). School isolation is done here:
 * school-level users only see their own school, subscription admins see all schools or the one
 * chosen with the X-School-Id header.
 */
@Service
public class StudentService {

    private final StudentProfileRepository repository;
    private final SchoolScope schoolScope;

    public StudentService(StudentProfileRepository repository, SchoolScope schoolScope) {
        this.repository = repository;
        this.schoolScope = schoolScope;
    }

    @Transactional
    public StudentResponse create(SmsPrincipal principal, CreateStudentRequest request) {
        UUID schoolId = schoolScope.requireSchoolId(principal);
        StudentProfile profile = new StudentProfile(schoolId, request.email().trim().toLowerCase(Locale.ROOT),
                request.firstName().trim(), request.lastName().trim(), request.dateOfBirth(), principal.userId());
        return StudentResponse.from(repository.saveAndFlush(profile));
    }

    @Transactional(readOnly = true)
    public PageResponse<StudentResponse> search(SmsPrincipal principal, SearchStudentRequest request) {
        UUID schoolId = schoolScope.schoolId(principal).orElse(null);
        Specification<StudentProfile> specification = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (schoolId != null) {
                predicates.add(builder.equal(root.get("schoolId"), schoolId));
            }
            if (request.status() != null) {
                predicates.add(builder.equal(root.get("status"), request.status()));
            }
            if (request.name() != null && !request.name().isBlank()) {
                String pattern = "%" + request.name().trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get("firstName")), pattern),
                        builder.like(builder.lower(root.get("lastName")), pattern)));
            }
            return builder.and(predicates.toArray(new Predicate[0]));
        };

        int pageNo = request.pageNoOrDefault();
        int pageSize = request.pageSizeOrDefault();
        Page<StudentProfile> page = repository.findAll(specification,
                PageRequest.of(pageNo, pageSize, Sort.by("lastName", "firstName", "id")));
        return PageResponse.of(page.getContent().stream().map(StudentResponse::from).toList(), pageNo, pageSize,
                page.getTotalElements());
    }

    /** The caller's own profile. On the first call a pending profile with the same email is linked. */
    @Transactional
    public StudentResponse me(SmsPrincipal principal) {
        StudentProfile profile = repository.findByUserId(principal.userId()).orElseGet(() -> link(principal));
        return StudentResponse.from(profile);
    }

    private StudentProfile link(SmsPrincipal principal) {
        if (principal.email() == null) {
            throw notFound();
        }
        StudentProfile profile = repository.findFirstByEmailAndUserIdIsNull(principal.email())
                .filter(candidate -> candidate.getSchoolId().equals(principal.schoolId()))
                .orElseThrow(StudentService::notFound);
        profile.linkTo(principal.userId());
        return repository.saveAndFlush(profile);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "There is no student profile for this account");
    }
}
