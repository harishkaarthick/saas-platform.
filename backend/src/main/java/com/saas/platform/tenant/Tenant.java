package com.saas.platform.tenant;

import jakarta.persistence.*;
import org.hibernate.annotations.FilterDef;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.ParamDef;
import org.hibernate.type.SqlTypes;
import java.time.Instant;

/**
 * Canonical, single declaration of the {@code tenantFilter} FilterDef used across
 * the persistence unit (Ticket, TicketMessage, User, AiJob, ApiKey, AuditLog,
 * Subscription, UsageRecord, Notification, OutboxEvent, Attachment). Hibernate
 * resolves a FilterDef by name globally across the SessionFactory, so it only
 * needs to be declared once; each entity that is tenant-scoped only needs the
 * {@code @Filter} annotation referencing this name.
 */
@Entity
@Table(name = "tenants")
@FilterDef(name = "tenantFilter", parameters = @ParamDef(name = "tenantId", type = String.class))
public class Tenant {
    @Id
    @Column(name = "id")
    private String id;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "plan")
    private String plan = "STARTER";

    @Column(name = "stripe_customer_id")
    private String stripeCustomerId;

    @Column(name = "billing_email")
    private String billingEmail;

    @Column(name = "status")
    private String status = "ACTIVE";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "settings", columnDefinition = "jsonb")
    private String settings = "{}";

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    public Tenant() {}

    public Tenant(String id, String name, String plan) {
        this.id = id;
        this.name = name;
        this.plan = plan;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getPlan() { return plan; }
    public void setPlan(String plan) { this.plan = plan; }
    public String getStripeCustomerId() { return stripeCustomerId; }
    public void setStripeCustomerId(String stripeCustomerId) { this.stripeCustomerId = stripeCustomerId; }
    public String getBillingEmail() { return billingEmail; }
    public void setBillingEmail(String billingEmail) { this.billingEmail = billingEmail; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getSettings() { return settings; }
    public void setSettings(String settings) { this.settings = settings; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}