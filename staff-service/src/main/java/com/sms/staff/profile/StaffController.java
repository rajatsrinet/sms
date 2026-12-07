package com.sms.staff.profile;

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
@RequestMapping("/sms/staff")
@Tag(name = "Staff", description = "Staff profiles (admins, principals, teachers). Every call is limited to the "
        + "caller's subscription, and school-level users only see their own school.")
public class StaffController {

    private final StaffService service;

    public StaffController(StaffService service) {
        this.service = service;
    }

    /**
     * The permission depends on the role in the body (REGISTER_ADMIN / REGISTER_PRINCIPAL /
     * REGISTER_TEACHER), so it is checked in the service and not with an annotation.
     */
    @Operation(summary = "Register a staff member",
            description = "Creates a PENDING_LOGIN profile in the caller's school. The permission depends on the role "
                    + "in the body: REGISTER_ADMIN (SUBSCRIPTION_ADMIN, ADMIN), REGISTER_PRINCIPAL (ADMIN), "
                    + "REGISTER_TEACHER (ADMIN, PRINCIPAL). The person is linked to their account on their first "
                    + "GET /sms/staff/me.",
            parameters = @Parameter(name = "X-School-Id", in = ParameterIn.HEADER, required = false,
                    description = "Subscription admins only (required for them): the school to register in. It must "
                            + "be an active school of their subscription. Ignored for school-level users.",
                    schema = @Schema(type = "string", format = "uuid")))
    @ApiResponse(responseCode = "201", description = "The profile was created")
    @ApiResponse(responseCode = "400", description = "The body is invalid or malformed, or a subscription admin sent no X-School-Id",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "The token has no SMS role or tenant, the caller may not register "
            + "this role, or X-School-Id is not a school of the subscription",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "A staff member with this email already exists in the subscription",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @PostMapping("/profile")
    public ResponseEntity<StaffResponse> create(@Parameter(hidden = true) SmsPrincipal principal,
            @Valid @RequestBody CreateStaffRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(principal, request));
    }

    @Operation(summary = "Search staff",
            description = "A page of staff sorted by last name, filtered by name, role and status. Needs VIEW_STAFF "
                    + "(roles ADMIN, PRINCIPAL and SUBSCRIPTION_ADMIN). School-level users get their own school; "
                    + "subscription admins get every school of the subscription, or one school with the "
                    + "X-School-Id header.",
            parameters = @Parameter(name = "X-School-Id", in = ParameterIn.HEADER, required = false,
                    description = "Subscription admins only: limit the result to this school (must belong to the "
                            + "subscription). Ignored for school-level users.",
                    schema = @Schema(type = "string", format = "uuid")))
    @ApiResponse(responseCode = "200", description = "One page of staff")
    @ApiResponse(responseCode = "400", description = "The filters are invalid, for example a page size above 100",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "The token has no SMS role or tenant, the role may not view staff, "
            + "or X-School-Id is not a school of the subscription",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @PostMapping("/search")
    @PreAuthorize("hasAuthority('VIEW_STAFF')")
    public PageResponse<StaffResponse> search(@Parameter(hidden = true) SmsPrincipal principal,
            @Valid @RequestBody SearchStaffRequest request) {
        return service.search(principal, request);
    }

    @Operation(summary = "My staff profile",
            description = "The signed-in staff member's own profile. On the first call a PENDING_LOGIN profile with the "
                    + "same email, in the same school, is linked to the account and becomes ACTIVE.")
    @ApiResponse(responseCode = "200", description = "The profile")
    @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "The token has no SMS role or tenant",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "There is no staff profile for this account (subscription admins "
            + "have none)",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @GetMapping("/me")
    @PreAuthorize("hasAuthority('VIEW_OWN_PROFILE')")
    public StaffResponse me(@Parameter(hidden = true) SmsPrincipal principal) {
        return service.me(principal);
    }
}
