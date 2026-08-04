package com.saas.platform.billing;

import com.saas.platform.tenant.Tenant;
import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "usage_records")
@Filter(name = "tenantFilter", condition = "tenant_id = :tenantId")
public class UsageRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @Column(name = "usage_type", nullable = false)
    private String usageType;

    @Column(name = "quantity", nullable = false)
    private long quantity;

    @Column(name = "recorded_at")
    private Instant recordedAt = Instant.now();

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public String getUsageType() { return usageType; }
    public void setUsageType(String usageType) { this.usageType = usageType; }
    public long getQuantity() { return quantity; }
    public void setQuantity(long quantity) { this.quantity = quantity; }
    public Instant getRecordedAt() { return recordedAt; }
}
