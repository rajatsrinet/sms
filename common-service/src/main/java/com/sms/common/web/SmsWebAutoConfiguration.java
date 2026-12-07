package com.sms.common.web;

import java.util.List;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.sms.common.security.SmsPrincipalArgumentResolver;
import com.sms.common.security.SmsPrincipalProvider;
import com.sms.common.security.SmsSecurityAutoConfiguration;
import com.sms.common.tenancy.SchoolScope;

/** Error handling, the {@code SmsPrincipal} controller argument and the school scope. */
@AutoConfiguration(after = SmsSecurityAutoConfiguration.class)
public class SmsWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ApiErrorHandler apiErrorHandler() {
        return new ApiErrorHandler();
    }

    @Bean
    @ConditionalOnMissingBean
    public SchoolScope schoolScope() {
        return new SchoolScope();
    }

    @Bean
    public WebMvcConfigurer smsPrincipalWebMvcConfigurer(SmsPrincipalProvider provider) {
        return new WebMvcConfigurer() {
            @Override
            public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
                resolvers.add(new SmsPrincipalArgumentResolver(provider));
            }
        };
    }
}
