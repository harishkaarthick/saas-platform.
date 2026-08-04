package com.saas.platform.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saas.platform.analytics.DashboardPreferenceDtos.DashboardLayoutResponse;
import com.saas.platform.analytics.DashboardPreferenceDtos.WidgetLayoutItem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Stores each user's Analytics dashboard customization (widget visibility,
 * order, and size). Falls back to an empty layout — meaning "use the
 * frontend's built-in defaults" — when nothing has been saved yet.
 */
@Service
public class DashboardPreferenceService {

    private final DashboardPreferenceRepository repository;
    private final ObjectMapper objectMapper;

    public DashboardPreferenceService(DashboardPreferenceRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public DashboardLayoutResponse getLayout(String tenantId, UUID userId) {
        return repository.findByTenantIdAndUserId(tenantId, userId)
            .map(pref -> new DashboardLayoutResponse(parse(pref.getLayout()), false))
            .orElseGet(() -> new DashboardLayoutResponse(List.of(), true));
    }

    @Transactional
    public DashboardLayoutResponse saveLayout(String tenantId, UUID userId, List<WidgetLayoutItem> layout) {
        if (layout == null || layout.size() > 100) {
            throw new IllegalArgumentException("Layout must contain between 0 and 100 widgets");
        }
        DashboardPreference pref = repository.findByTenantIdAndUserId(tenantId, userId)
            .orElseGet(() -> {
                DashboardPreference created = new DashboardPreference();
                created.setTenantId(tenantId);
                created.setUserId(userId);
                return created;
            });
        pref.setLayout(write(layout));
        pref.setUpdatedAt(Instant.now());
        repository.save(pref);
        return new DashboardLayoutResponse(layout, false);
    }

    @Transactional
    public void resetLayout(String tenantId, UUID userId) {
        repository.deleteByTenantIdAndUserId(tenantId, userId);
    }

    private List<WidgetLayoutItem> parse(String json) {
        try {
            return objectMapper.readValue(json,
                objectMapper.getTypeFactory().constructCollectionType(List.class, WidgetLayoutItem.class));
        } catch (Exception e) {
            return List.of();
        }
    }

    private String write(List<WidgetLayoutItem> layout) {
        try {
            return objectMapper.writeValueAsString(layout);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize dashboard layout", e);
        }
    }
}
