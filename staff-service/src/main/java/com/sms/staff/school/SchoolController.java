package com.sms.staff.school;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sms.common.web.ApiError;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/sms/schools")
@Tag(name = "Schools", description = "The schools of the caller's subscription (phase 1: maintained by the operator)")
public class SchoolController {

    private final SchoolRepository repository;

    public SchoolController(SchoolRepository repository) {
        this.repository = repository;
    }

    @Operation(summary = "List schools",
            description = "The active schools of the caller's subscription, by name. It feeds the UI's school "
                    + "switcher; the id is what subscription admins send as X-School-Id. Any signed-in user may call it.")
    @ApiResponse(responseCode = "200", description = "The schools, possibly empty")
    @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "The token has no SMS role or tenant",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public List<SchoolResponse> list() {
        return repository.findByActiveTrueOrderByName().stream().map(SchoolResponse::from).toList();
    }
}
