package com.sms.common.security;

import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import com.sms.common.web.ApiException;

/** Gives access to the signed-in {@link SmsPrincipal} of the current request. */
public class SmsPrincipalProvider {

    private final SmsClaimsProperties claims;

    public SmsPrincipalProvider(SmsClaimsProperties claims) {
        this.claims = claims;
    }

    /** Empty when nobody is signed in with a token. Throws 403 when the token's SMS claims are invalid. */
    public Optional<SmsPrincipal> currentOptional() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token) {
            return Optional.of(SmsPrincipal.from(token.getToken(), claims));
        }
        return Optional.empty();
    }

    public SmsPrincipal current() {
        return currentOptional()
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Authentication is required"));
    }
}
