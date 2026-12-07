package com.sms.staff.profile;

import com.sms.common.security.Permission;

import io.swagger.v3.oas.annotations.media.Schema;

/** The kinds of staff profile, each created with its own register permission. */
@Schema(description = "The kind of staff profile")
public enum StaffRole {
    ADMIN(Permission.REGISTER_ADMIN),
    PRINCIPAL(Permission.REGISTER_PRINCIPAL),
    TEACHER(Permission.REGISTER_TEACHER);

    private final Permission registerPermission;

    StaffRole(Permission registerPermission) {
        this.registerPermission = registerPermission;
    }

    public Permission registerPermission() {
        return registerPermission;
    }
}
