package com.saas.platform.analytics;

import java.util.List;

public class DashboardPreferenceDtos {

    /** A single widget's placement. `id` matches a widget key known to the frontend. */
    public record WidgetLayoutItem(String id, boolean visible, int order, String size) {}

    public record DashboardLayoutResponse(List<WidgetLayoutItem> layout, boolean isDefault) {}

    public record SaveLayoutRequest(List<WidgetLayoutItem> layout) {}
}
