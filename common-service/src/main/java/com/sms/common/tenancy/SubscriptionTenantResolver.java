package com.sms.common.tenancy;

import java.util.UUID;

import org.hibernate.context.spi.CurrentTenantIdentifierResolver;

import com.sms.common.security.SmsPrincipal;
import com.sms.common.security.SmsPrincipalProvider;
import com.sms.common.web.ApiException;

/**
 * Tells Hibernate which subscription (tenant) the current request belongs to, taken from the
 * verified token. With no usable token it returns {@link #NO_TENANT}, which matches no rows, so a
 * missing tenant can never expose data.
 */
public class SubscriptionTenantResolver implements CurrentTenantIdentifierResolver<UUID> {

    public static final UUID NO_TENANT = new UUID(0L, 0L);

    private final SmsPrincipalProvider provider;

    public SubscriptionTenantResolver(SmsPrincipalProvider provider) {
        this.provider = provider;
    }

    @Override
    public UUID resolveCurrentTenantIdentifier() {
        try {
            return provider.currentOptional()
                    .map(SmsPrincipal::subscriptionId)
                    .orElse(NO_TENANT);
        } catch (ApiException e) {
            return NO_TENANT;
        }
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return true;
    }
}
