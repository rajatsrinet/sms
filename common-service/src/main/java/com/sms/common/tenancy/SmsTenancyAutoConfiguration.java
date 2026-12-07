package com.sms.common.tenancy;

import org.hibernate.cfg.AvailableSettings;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;

import com.sms.common.security.SmsPrincipalProvider;
import com.sms.common.security.SmsSecurityAutoConfiguration;

/** Registers the subscription tenant resolver with Hibernate (only in services that use JPA). */
@AutoConfiguration(before = HibernateJpaAutoConfiguration.class, after = SmsSecurityAutoConfiguration.class)
@ConditionalOnClass({ HibernatePropertiesCustomizer.class, CurrentTenantIdentifierResolver.class })
public class SmsTenancyAutoConfiguration {

    @Bean
    public SubscriptionTenantResolver subscriptionTenantResolver(SmsPrincipalProvider provider) {
        return new SubscriptionTenantResolver(provider);
    }

    @Bean
    public HibernatePropertiesCustomizer smsTenantHibernateCustomizer(SubscriptionTenantResolver resolver) {
        return properties -> properties.put(AvailableSettings.MULTI_TENANT_IDENTIFIER_RESOLVER, resolver);
    }
}
