package com.sms.common.security;

import java.io.IOException;

import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import com.sms.common.web.ApiError;
import com.sms.common.web.ApiException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Rejects a valid token that lacks the SMS claims (role, subscription, school) with a clear
 * 403 message, before any controller runs.
 */
public class SmsClaimsFilter extends OncePerRequestFilter {

    private final SmsClaimsProperties claims;

    public SmsClaimsFilter(SmsClaimsProperties claims) {
        this.claims = claims;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token) {
            try {
                SmsPrincipal.from(token.getToken(), claims);
            } catch (ApiException e) {
                response.setStatus(e.getStatus().value());
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getWriter().write(ApiError.of(e.getStatus(), e.getMessage(), request.getRequestURI()).toJson());
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
