package com.sms.staff.profile;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@Schema(description = "Search filters and paging. Every field is optional; an empty body lists the first 10 staff members.")
public record SearchStaffRequest(
        @Schema(description = "Zero-based page number", example = "0", defaultValue = "0", minimum = "0")
        @Min(0) Integer pageNo,

        @Schema(description = "Page size, 1 to 100", example = "10", defaultValue = "10", minimum = "1", maximum = "100")
        @Min(1) @Max(100) Integer pageSize,

        @Schema(description = "Part of the first or last name, case-insensitive", example = "sharma")
        String name,

        @Schema(description = "Only staff with this role")
        StaffRole role,

        @Schema(description = "Only staff with this status")
        StaffStatus status) {

    public int pageNoOrDefault() {
        return pageNo == null ? 0 : pageNo;
    }

    public int pageSizeOrDefault() {
        return pageSize == null ? 10 : pageSize;
    }
}
