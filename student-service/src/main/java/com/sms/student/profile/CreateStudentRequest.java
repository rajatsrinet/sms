package com.sms.student.profile;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;

@Schema(description = "A new student. The student can sign in once their account has been set up.")
public record CreateStudentRequest(
        @Schema(description = "Sign-in email. Unique within the subscription; stored in lower case. "
                + "Used to link the profile to the student's account on the first sign-in.",
                example = "asha.rao@greenwood.edu")
        @NotBlank @Email @Size(max = 200) String email,

        @Schema(description = "First name", example = "Asha", maxLength = 100)
        @NotBlank @Size(max = 100) String firstName,

        @Schema(description = "Last name", example = "Rao", maxLength = 100)
        @NotBlank @Size(max = 100) String lastName,

        @Schema(description = "Date of birth, in the past (yyyy-MM-dd)", example = "2012-04-09", type = "string",
                format = "date")
        @NotNull @Past LocalDate dateOfBirth) {
}
