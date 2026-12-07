package com.sms.student.profile;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Where a student profile is in its life cycle")
public enum StudentStatus {
    /** Profile created by a school admin; the student has not signed in yet. */
    PENDING_LOGIN,
    /** Linked to the Entra account on the first sign-in. */
    ACTIVE,
    INACTIVE
}
