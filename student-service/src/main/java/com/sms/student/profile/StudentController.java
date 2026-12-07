package com.sms.student.profile;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sms.common.security.SmsPrincipal;
import com.sms.common.web.ApiError;
import com.sms.common.web.PageResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/sms/student")
@Tag(name = "Students", description = "Student profiles. Every call is limited to the caller's subscription, and "
        + "school-level users only see their own school.")
public class StudentController {

    private final StudentService service;

    public StudentController(StudentService service) {
        this.service = service;
    }

    @Operation(summary = "Register a student",
            description = "Creates a PENDING_LOGIN profile in the caller's school. Needs REGISTER_STUDENT "
                    + "(roles ADMIN and PRINCIPAL). The student is linked to their account on their first "
                    + "GET /sms/student/me.",
            parameters = @Parameter(name = "X-School-Id", in = ParameterIn.HEADER, required = false,
                    description = "Subscription admins only: the school to register in. Ignored for school-level users.",
                    schema = @Schema(type = "string", format = "uuid")))
    @ApiResponse(responseCode = "201", description = "The profile was created")
    @ApiResponse(responseCode = "400", description = "The body is invalid or malformed",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "The token has no SMS role or tenant, or the role may not register students",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "A student with this email already exists in the subscription",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @PostMapping("/profile")
    @PreAuthorize("hasAuthority('REGISTER_STUDENT')")
    public ResponseEntity<StudentResponse> create(@Parameter(hidden = true) SmsPrincipal principal,
            @Valid @RequestBody CreateStudentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(principal, request));
    }

    @Operation(summary = "Search students",
            description = "A page of students sorted by last name, filtered by name and status. Needs VIEW_STUDENTS "
                    + "(roles ADMIN, PRINCIPAL, TEACHER and SUBSCRIPTION_ADMIN). School-level users get their own "
                    + "school; subscription admins get every school of the subscription, or one school with the "
                    + "X-School-Id header.",
            parameters = @Parameter(name = "X-School-Id", in = ParameterIn.HEADER, required = false,
                    description = "Subscription admins only: limit the result to this school. Ignored for school-level users.",
                    schema = @Schema(type = "string", format = "uuid")))
    @ApiResponse(responseCode = "200", description = "One page of students")
    @ApiResponse(responseCode = "400", description = "The filters are invalid, for example a page size above 100",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "The token has no SMS role or tenant, or the role may not view students",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @PostMapping("/search")
    @PreAuthorize("hasAuthority('VIEW_STUDENTS')")
    public PageResponse<StudentResponse> search(@Parameter(hidden = true) SmsPrincipal principal,
            @Valid @RequestBody SearchStudentRequest request) {
        return service.search(principal, request);
    }

    @Operation(summary = "My student profile",
            description = "The signed-in student's own profile. On the first call a PENDING_LOGIN profile with the "
                    + "same email, in the same school, is linked to the account and becomes ACTIVE.")
    @ApiResponse(responseCode = "200", description = "The profile")
    @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "The token has no SMS role or tenant",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "There is no student profile for this account",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @GetMapping("/me")
    @PreAuthorize("hasAuthority('VIEW_OWN_PROFILE')")
    public StudentResponse me(@Parameter(hidden = true) SmsPrincipal principal) {
        return service.me(principal);
    }
}
