package com.sms.staff.school;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "A school of the caller's subscription")
public record SchoolResponse(
        @Schema(description = "School id; the value of the X-School-Id header") UUID id,
        @Schema(description = "Short code, unique within the subscription", example = "NORTH") String code,
        @Schema(description = "Display name", example = "Greenwood North") String name) {

    static SchoolResponse from(School school) {
        return new SchoolResponse(school.getId(), school.getCode(), school.getName());
    }
}
