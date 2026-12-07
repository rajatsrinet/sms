package com.sms.common.security;

/** What a user may do. Code checks permissions, never role names. */
public enum Permission {
    REGISTER_ADMIN,
    REGISTER_PRINCIPAL,
    REGISTER_TEACHER,
    REGISTER_STUDENT,
    VIEW_STAFF,
    VIEW_STUDENTS,
    VIEW_OWN_PROFILE
}
