package com.matra.grocery.spi;

import java.util.Optional;

public interface QuickCommerceProvider {

    QuickCommercePlatform platform();

    QuickCommerceAvailability checkAvailability(QuickCommerceCartDraft draft);

    Optional<String> buildCartDeepLink(QuickCommerceCartDraft draft);
}
