package com.sms.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Names of the token claims. Configurable because Entra may emit custom user attributes under a
 * generated name such as {@code extension_<appId>_sms_subscription}.
 */
@ConfigurationProperties(prefix = "sms.security.claims")
public class SmsClaimsProperties {

    private String userId = "oid";
    private String email = "email";
    private String name = "name";
    private String roles = "roles";
    private String subscription = "sms_subscription";
    private String school = "sms_school";

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getRoles() {
        return roles;
    }

    public void setRoles(String roles) {
        this.roles = roles;
    }

    public String getSubscription() {
        return subscription;
    }

    public void setSubscription(String subscription) {
        this.subscription = subscription;
    }

    public String getSchool() {
        return school;
    }

    public void setSchool(String school) {
        this.school = school;
    }
}
