package com.sms.common.security;

import java.util.Optional;

/** User types. They are the app roles defined on the Entra app registration (the {@code roles} claim). */
public enum Role {

    SUPER_ADMIN(Level.PLATFORM),
    SUBSCRIPTION_ADMIN(Level.SUBSCRIPTION),
    ADMIN(Level.SCHOOL),
    PRINCIPAL(Level.SCHOOL),
    TEACHER(Level.SCHOOL),
    STUDENT(Level.SCHOOL);

    private enum Level { PLATFORM, SUBSCRIPTION, SCHOOL }

    private final Level level;

    Role(Level level) {
        this.level = level;
    }

    /** Belongs to one school; the token must carry the school claim. */
    public boolean isSchoolLevel() {
        return level == Level.SCHOOL;
    }

    /** Works on all schools of its subscription; has no school of its own. */
    public boolean isSubscriptionWide() {
        return level == Level.SUBSCRIPTION;
    }

    /** Platform operator; belongs to no subscription. */
    public boolean isPlatform() {
        return level == Level.PLATFORM;
    }

    public static Optional<Role> from(String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(value.trim().toUpperCase()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
