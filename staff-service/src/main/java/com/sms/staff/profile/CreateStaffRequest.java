package com.sms.staff.profile;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "A new staff member. They can sign in once their account has been set up.")
public record CreateStaffRequest(
        @Schema(description = "Sign-in email. Unique within the subscription; stored in lower case. "
                + "Used to link the profile to the person's account on the first sign-in.",
                example = "anita.sharma@greenwood.edu")
        @NotBlank @Email @Size(max = 200) String email,

        @Schema(description = "First name", example = "Anita", maxLength = 100)
        @NotBlank @Size(max = 100) String firstName,

        @Schema(description = "Last name", example = "Sharma", maxLength = 100)
        @NotBlank @Size(max = 100) String lastName,

        @Schema(description = "The kind of staff profile. Each needs its own permission: ADMIN needs REGISTER_ADMIN, "
                + "PRINCIPAL needs REGISTER_PRINCIPAL, TEACHER needs REGISTER_TEACHER.")
        @NotNull StaffRole role,

        @Schema(description = "Optional, for example the subject taught", example = "Mathematics", maxLength = 100,
                nullable = true)
        @Size(max = 100) String designation,

        @Schema(description = "Optional (yyyy-MM-dd)", example = "2024-06-01", type = "string", format = "date",
                nullable = true)
        LocalDate joiningDate) {
}
