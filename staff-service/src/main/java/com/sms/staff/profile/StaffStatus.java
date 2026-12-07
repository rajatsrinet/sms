package com.sms.staff.profile;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Where a staff profile is in its life cycle")
public enum StaffStatus {
    /** Profile created by an admin; the staff member has not signed in yet. */
    PENDING_LOGIN,
    /** Linked to the Entra account on the first sign-in. */
    ACTIVE,
    INACTIVE
}
