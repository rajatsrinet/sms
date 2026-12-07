package com.sms.student.profile;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "A student profile")
public record StudentResponse(
        @Schema(description = "Profile id") UUID id,
        @Schema(description = "School the student belongs to") UUID schoolId,
        @Schema(description = "Entra object id of the student's account; empty until the first sign-in",
                nullable = true) UUID userId,
        @Schema(description = "Email, lower case", example = "asha.rao@greenwood.edu") String email,
        @Schema(example = "Asha") String firstName,
        @Schema(example = "Rao") String lastName,
        @Schema(description = "yyyy-MM-dd", example = "2012-04-09", type = "string", format = "date")
        LocalDate dateOfBirth,
        @Schema(description = "PENDING_LOGIN until the student signs in for the first time, then ACTIVE")
        StudentStatus status,
        @Schema(description = "When the profile was created (UTC)") Instant createdAt) {

    static StudentResponse from(StudentProfile profile) {
        return new StudentResponse(profile.getId(), profile.getSchoolId(), profile.getUserId(), profile.getEmail(),
                profile.getFirstName(), profile.getLastName(), profile.getDateOfBirth(), profile.getStatus(),
                profile.getCreatedAt());
    }
}
