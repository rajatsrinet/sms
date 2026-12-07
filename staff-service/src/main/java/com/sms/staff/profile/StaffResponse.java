package com.sms.staff.profile;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "A staff profile")
public record StaffResponse(
        @Schema(description = "Profile id") UUID id,
        @Schema(description = "School the staff member belongs to") UUID schoolId,
        @Schema(description = "Entra object id of the person's account; empty until the first sign-in",
                nullable = true) UUID userId,
        @Schema(description = "Email, lower case", example = "anita.sharma@greenwood.edu") String email,
        @Schema(example = "Anita") String firstName,
        @Schema(example = "Sharma") String lastName,
        StaffRole role,
        @Schema(example = "Mathematics", nullable = true) String designation,
        @Schema(description = "yyyy-MM-dd", example = "2024-06-01", type = "string", format = "date", nullable = true)
        LocalDate joiningDate,
        @Schema(description = "PENDING_LOGIN until the person signs in for the first time, then ACTIVE")
        StaffStatus status,
        @Schema(description = "When the profile was created (UTC)") Instant createdAt) {

    static StaffResponse from(StaffProfile profile) {
        return new StaffResponse(profile.getId(), profile.getSchoolId(), profile.getUserId(), profile.getEmail(),
                profile.getFirstName(), profile.getLastName(), profile.getRole(), profile.getDesignation(),
                profile.getJoiningDate(), profile.getStatus(), profile.getCreatedAt());
    }
}
