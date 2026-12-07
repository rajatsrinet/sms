package com.sms.common.security;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Turns a service into an Entra resource server: validates the bearer token, maps the {@code roles}
 * claim to permission authorities, and requires a token for everything except health and API docs.
 * The issuer and audience come from {@code spring.security.oauth2.resourceserver.jwt.*}.
 */
@AutoConfiguration(beforeName = {
        "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
        "org.springframework.boot.security.oauth2.server.resource.autoconfigure.servlet.OAuth2ResourceServerAutoConfiguration" })
@EnableConfigurationProperties(SmsClaimsProperties.class)
@EnableMethodSecurity
public class SmsSecurityAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public SmsPrincipalProvider smsPrincipalProvider(SmsClaimsProperties claims) {
        return new SmsPrincipalProvider(claims);
    }

    @Bean
    @ConditionalOnMissingBean(name = "smsJwtAuthenticationConverter")
    public Converter<Jwt, AbstractAuthenticationToken> smsJwtAuthenticationConverter(SmsClaimsProperties claims) {
        return jwt -> {
            List<String> roles = jwt.getClaimAsStringList(claims.getRoles());
            List<GrantedAuthority> authorities = new ArrayList<>(RolePermissions.forRoles(roles));
            if (roles != null) {
                roles.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
            }
            return new JwtAuthenticationToken(jwt, authorities, jwt.getClaimAsString(claims.getUserId()));
        };
    }

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    public SecurityFilterChain smsSecurityFilterChain(HttpSecurity http, SmsClaimsProperties claims,
            Converter<Jwt, AbstractAuthenticationToken> smsJwtAuthenticationConverter) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/actuator/health/**", "/v3/api-docs/**", "/swagger-ui/**",
                                "/swagger-ui.html", "/error")
                        .permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(smsJwtAuthenticationConverter)))
                .addFilterAfter(new SmsClaimsFilter(claims), BearerTokenAuthenticationFilter.class)
                .build();
    }
}
