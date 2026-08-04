package com.saas.platform.billing;

import com.saas.platform.tenant.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "usage_cycle_snapshots")
public class UsageCycleSnapshot {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @Column(name = "cycle_start", nullable = false)
    private Instant cycleStart;

    @Column(name = "cycle_end", nullable = false)
    private Instant cycleEnd;

    @Column(name = "usage_type", nullable = false)
    private String usageType;

    @Column(name = "quantity", nullable = false)
    private long quantity;

    @Column(name = "computed_at")
    private Instant computedAt = Instant.now();

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public Instant getCycleStart() { return cycleStart; }
    public void setCycleStart(Instant cycleStart) { this.cycleStart = cycleStart; }
    public Instant getCycleEnd() { return cycleEnd; }
    public void setCycleEnd(Instant cycleEnd) { this.cycleEnd = cycleEnd; }
    public String getUsageType() { return usageType; }
    public void setUsageType(String usageType) { this.usageType = usageType; }
    public long getQuantity() { return quantity; }
    public void setQuantity(long quantity) { this.quantity = quantity; }
    public Instant getComputedAt() { return computedAt; }
}
