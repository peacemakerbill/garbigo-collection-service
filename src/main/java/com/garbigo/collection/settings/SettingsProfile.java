package com.garbigo.collection.settings;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * What is particular to this service: its name, the settings that only change after a restart because a bean builds
 * something from them once, and its feature switches. The restart list is worked out from the source: a value read in a
 * configuration class, in a constructor or in a start-up method belongs there.
 */
@Component
public class SettingsProfile {

    public String id() {
        return "collection";
    }

    public String name() {
        return "Collection service";
    }

    /** Settings read once at start-up. */
    public Set<String> restartKeys() {
        return Set.of("app.url", "cors.allowed-origin-patterns", "internal.api-key", "jwt.secret", "maps.fallback-to-osm", "maps.google.api-key", "maps.osm.nominatim-url", "rabbitmq.queue.user-created", "rate-limit.requests-per-minute", "scheduling.recurring-requests.run-at-hour-utc", "scheduling.recurring-requests.run-at-minute-utc", "scheduling.user-directory-sync.interval-minutes", "scheduling.user-directory-sync.run-on-startup", "scheduling.user-directory-sync.startup-retry-attempts", "scheduling.user-directory-sync.startup-retry-delay-seconds", "services.auth.base-url", "spring.mail.host", "spring.mail.password", "spring.mail.port", "spring.mail.username");
    }

    /** Settings shown but not changeable here. */
    public Set<String> lockedKeys() {
        return Set.of();
    }

    /** Feature switches. */
    public List<SettingDef> extras() {
        return List.of(SettingDef.feature("feature.collection-requests", "New collection requests", "Clients can request a waste pickup."),
                SettingDef.feature("feature.sewage-requests", "New sewage requests", "Clients can request a sewage service."));
    }

    /** The requests each feature switch stops. */
    public List<SettingsCatalog.FeatureRoute> routes() {
        return List.of(new SettingsCatalog.FeatureRoute("POST", "=/api/v1/collections", "feature.collection-requests", "New pickup requests are switched off for now. Please try again later."),
                new SettingsCatalog.FeatureRoute("POST", "=/api/v1/sewage-requests", "feature.sewage-requests", "New sewage requests are switched off for now. Please try again later."));
    }
}
