package com.sms.staff.profile;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sms.common.security.SmsPrincipal;
import com.sms.common.tenancy.SchoolScope;
import com.sms.common.web.ApiException;
import com.sms.common.web.PageResponse;
import com.sms.staff.school.SchoolRepository;

import jakarta.persistence.criteria.Predicate;

/**
 * Subscription isolation is done by Hibernate (the tenant filter). School isolation is done here:
 * school-level users only see their own school, subscription admins see all schools or the one
 * chosen with the X-School-Id header, which must belong to their subscription.
 */
@Service
public class StaffService {

    private final StaffProfileRepository repository;
    private final SchoolRepository schools;
    private final SchoolScope schoolScope;

    public StaffService(StaffProfileRepository repository, SchoolRepository schools, SchoolScope schoolScope) {
        this.repository = repository;
        this.schools = schools;
        this.schoolScope = schoolScope;
    }

    @Transactional
    public StaffResponse create(SmsPrincipal principal, CreateStaffRequest request) {
        if (!principal.has(request.role().registerPermission())) {
            throw new AccessDeniedException("Not allowed to register " + request.role());
        }
        UUID schoolId = schoolScope.requireSchoolId(principal);
        verifySchool(principal, schoolId);
        StaffProfile profile = new StaffProfile(schoolId, request.email().trim().toLowerCase(Locale.ROOT),
                request.firstName().trim(), request.lastName().trim(), request.role(),
                blankToNull(request.designation()), request.joiningDate(), principal.userId());
        return StaffResponse.from(repository.saveAndFlush(profile));
    }

    @Transactional(readOnly = true)
    public PageResponse<StaffResponse> search(SmsPrincipal principal, SearchStaffRequest request) {
        Optional<UUID> school = schoolScope.schoolId(principal);
        school.ifPresent(schoolId -> verifySchool(principal, schoolId));
        UUID schoolId = school.orElse(null);

        Specification<StaffProfile> specification = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (schoolId != null) {
                predicates.add(builder.equal(root.get("schoolId"), schoolId));
            }
            if (request.role() != null) {
                predicates.add(builder.equal(root.get("role"), request.role()));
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
        Page<StaffProfile> page = repository.findAll(specification,
                PageRequest.of(pageNo, pageSize, Sort.by("lastName", "firstName", "id")));
        return PageResponse.of(page.getContent().stream().map(StaffResponse::from).toList(), pageNo, pageSize,
                page.getTotalElements());
    }

    /** The caller's own profile. On the first call a pending profile with the same email is linked. */
    @Transactional
    public StaffResponse me(SmsPrincipal principal) {
        StaffProfile profile = repository.findByUserId(principal.userId()).orElseGet(() -> link(principal));
        return StaffResponse.from(profile);
    }

    private StaffProfile link(SmsPrincipal principal) {
        if (principal.email() == null) {
            throw notFound();
        }
        StaffProfile profile = repository.findFirstByEmailAndUserIdIsNull(principal.email())
                .filter(candidate -> candidate.getSchoolId().equals(principal.schoolId()))
                .orElseThrow(StaffService::notFound);
        profile.linkTo(principal.userId());
        return repository.saveAndFlush(profile);
    }

    /** A school named in the header must be an active school of the caller's subscription. */
    private void verifySchool(SmsPrincipal principal, UUID schoolId) {
        if (schoolScope.isFromHeader(principal)
                && schools.findById(schoolId).filter(school -> school.isActive()).isEmpty()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "That school is not part of your subscription");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "There is no staff profile for this account");
    }
}
