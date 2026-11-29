package com.evpnc.hub.echx;

import com.evpnc.hub.core.profile.ProfileDocument;
import com.evpnc.hub.core.profile.Profiles;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Typed view on {@code e-clearing-echx-ocpi-2.2.1.profile.yaml}. */
public final class EchxProfile {
    public static final String FILE = "e-clearing-echx-ocpi-2.2.1.profile.yaml";

    private final ProfileDocument document;
    private final List<String> offeredVersions;
    private final String qaHost;
    private final boolean followLinkHeader;
    private final boolean xTotalCountReliable;
    private final Map<String, Integer> maxLimits;
    private final String missingFieldPlaceholder;
    private final Set<String> supportedModules;
    private final int cdrRetentionDays;

    public EchxProfile(ProfileDocument document) {
        this.document = document;
        this.offeredVersions = List.copyOf(document.stringList("versions.offered.value"));
        this.qaHost = document.string("hub.hosts.qa.value");
        this.followLinkHeader = document.bool("transport.pagination.follow_link_header.value");
        this.xTotalCountReliable = document.bool("transport.pagination.x_total_count_reliable.value");
        Map<String, Object> rawLimits = document.map("transport.pagination.max_limit");
        Map<String, Integer> limits = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : rawLimits.entrySet()) {
            if (entry.getValue() instanceof Number n) {
                limits.put(entry.getKey(), n.intValue());
            }
        }
        this.maxLimits = Map.copyOf(limits);
        this.missingFieldPlaceholder = document.string("data_quality.missing_required_field_placeholder.value");
        this.supportedModules = Set.copyOf(document.stringList("modules.supported.value"));
        this.cdrRetentionDays = document.integer("cdrs.retention_days.value");
    }

    public static EchxProfile load() {
        return new EchxProfile(Profiles.fromClasspath(FILE));
    }

    public ProfileDocument document() {
        return document;
    }

    public List<String> offeredVersions() {
        return offeredVersions;
    }

    public String qaHost() {
        return qaHost;
    }

    public boolean followLinkHeader() {
        return followLinkHeader;
    }

    public boolean xTotalCountReliable() {
        return xTotalCountReliable;
    }

    public int maxLimit(String module) {
        Integer limit = maxLimits.get(module);
        if (limit == null) {
            throw new IllegalArgumentException("no ECHX pagination max_limit for module: " + module);
        }
        return limit;
    }

    public String missingFieldPlaceholder() {
        return missingFieldPlaceholder;
    }

    public Set<String> supportedModules() {
        return supportedModules;
    }

    public int cdrRetentionDays() {
        return cdrRetentionDays;
    }
}
