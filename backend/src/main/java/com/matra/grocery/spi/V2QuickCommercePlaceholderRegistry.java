package com.matra.grocery.spi;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class V2QuickCommercePlaceholderRegistry {

    private final boolean enabled;
    private final Map<QuickCommercePlatform, QuickCommerceProvider> providers;

    public V2QuickCommercePlaceholderRegistry(
            @Value("${matra.grocery.quick-commerce.enabled:false}") boolean enabled,
            List<QuickCommerceProvider> discoveredProviders
    ) {
        this.enabled = enabled;
        this.providers = new EnumMap<>(QuickCommercePlatform.class);
        if (discoveredProviders != null) {
            for (QuickCommerceProvider provider : discoveredProviders) {
                this.providers.put(provider.platform(), provider);
            }
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public List<QuickCommercePlatform> supportedPlatforms() {
        return List.of(QuickCommercePlatform.values());
    }

    public Optional<QuickCommerceProvider> getProvider(QuickCommercePlatform platform) {
        if (!enabled || platform == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(providers.get(platform));
    }
}
