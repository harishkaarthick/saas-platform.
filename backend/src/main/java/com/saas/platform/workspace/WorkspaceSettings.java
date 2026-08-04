package com.saas.platform.workspace;

import com.saas.platform.tenant.Tenant;
import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "workspace_settings")
@Filter(name = "tenantFilter", condition = "tenant_id = :tenantId")
public class WorkspaceSettings {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false, unique = true)
    private Tenant tenant;

    @Column(name = "notification_email_enabled")
    private boolean notificationEmailEnabled = true;

    @Column(name = "notification_digest_enabled")
    private boolean notificationDigestEnabled = true;

    @Column(name = "default_ticket_routing")
    private String defaultTicketRouting = "round_robin";

    @Column(name = "brand_color")
    private String brandColor = "#6366f1";

    @Column(name = "theme")
    private String theme = "system";

    @Column(name = "timezone")
    private String timezone = "UTC";

    @Column(name = "support_sender")
    private String supportSender = "support@example.com";

    @Column(name = "data_retention_days")
    private int dataRetentionDays = 365;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public boolean isNotificationEmailEnabled() { return notificationEmailEnabled; }
    public void setNotificationEmailEnabled(boolean notificationEmailEnabled) { this.notificationEmailEnabled = notificationEmailEnabled; }
    public boolean isNotificationDigestEnabled() { return notificationDigestEnabled; }
    public void setNotificationDigestEnabled(boolean notificationDigestEnabled) { this.notificationDigestEnabled = notificationDigestEnabled; }
    public String getDefaultTicketRouting() { return defaultTicketRouting; }
    public void setDefaultTicketRouting(String defaultTicketRouting) { this.defaultTicketRouting = defaultTicketRouting; }
    public String getBrandColor() { return brandColor; }
    public void setBrandColor(String brandColor) { this.brandColor = brandColor; }
    public String getTheme() { return theme; }
    public void setTheme(String theme) { this.theme = theme; }
    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = timezone; }
    public String getSupportSender() { return supportSender; }
    public void setSupportSender(String supportSender) { this.supportSender = supportSender; }
    public int getDataRetentionDays() { return dataRetentionDays; }
    public void setDataRetentionDays(int dataRetentionDays) { this.dataRetentionDays = dataRetentionDays; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
