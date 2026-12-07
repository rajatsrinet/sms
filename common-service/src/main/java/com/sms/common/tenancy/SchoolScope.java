package com.sms.common.tenancy;

import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.sms.common.security.SmsPrincipal;
import com.sms.common.web.ApiException;

/**
 * The effective school of a request.
 * <ul>
 *   <li>School-level user: always the school in the token; the {@code X-School-Id} header is ignored.</li>
 *   <li>Subscription-wide user: the {@code X-School-Id} header when present, otherwise empty,
 *       which means "all schools of the subscription" (lists only).</li>
 * </ul>
 * Whether a header school belongs to the subscription must be checked by the service that owns
 * the list of schools.
 */
public class SchoolScope {

    public static final String HEADER = "X-School-Id";

    public Optional<UUID> schoolId(SmsPrincipal principal) {
        if (principal.schoolId() != null) {
            return Optional.of(principal.schoolId());
        }
        return requestedSchool();
    }

    /** For create operations, which always target exactly one school. */
    public UUID requireSchoolId(SmsPrincipal principal) {
        return schoolId(principal).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                "The " + HEADER + " header is required to choose a school"));
    }

    /** True when the school comes from the header (subscription-wide user) and so needs checking. */
    public boolean isFromHeader(SmsPrincipal principal) {
        return principal.schoolId() == null && requestedSchool().isPresent();
    }

    private Optional<UUID> requestedSchool() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servlet)) {
            return Optional.empty();
        }
        String header = servlet.getRequest().getHeader(HEADER);
        if (header == null || header.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(header.trim()));
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "The " + HEADER + " header is not a valid id");
        }
    }
}
