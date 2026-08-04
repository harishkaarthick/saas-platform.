package com.saas.platform.account;

import com.saas.platform.tenant.Tenant;
import com.saas.platform.user.User;
import com.saas.platform.user.UserRole;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Join row: an Account's membership in one Tenant (workspace), carrying the role
 * for that workspace. Role lives here, NOT on Account - an Account can be OWNER
 * of one workspace and AGENT in another.
 *
 * {@code user} points at the pre-existing, tenant-scoped {@code users} row that
 * every other tenant-scoped table (tickets, audit logs, api keys, invites, ...)
 * still has foreign keys into. It is created/maintained alongside the Membership
 * so none of that existing FK graph needs to change; Membership is simply the new
 * source of truth for "does this account belong to this workspace, and with what
 * role" that the auth layer reads instead of assuming one user = one tenant.
 */
@Entity
@Table(name = "memberships")
public class Membership {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private UserRole role;

    @Column(name = "status", nullable = false)
    private String status = "ACTIVE"; // ACTIVE, SUSPENDED, REMOVED

    @Column(name = "joined_at")
    private Instant joinedAt = Instant.now();

    @Column(name = "removed_at")
    private Instant removedAt;

    @Column(name = "created_by_invitation_id")
    private UUID createdByInvitationId;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public Account getAccount() { return account; }
    public void setAccount(Account account) { this.account = account; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public UserRole getRole() { return role; }
    public void setRole(UserRole role) { this.role = role; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getJoinedAt() { return joinedAt; }
    public void setJoinedAt(Instant joinedAt) { this.joinedAt = joinedAt; }
    public Instant getRemovedAt() { return removedAt; }
    public void setRemovedAt(Instant removedAt) { this.removedAt = removedAt; }
    public UUID getCreatedByInvitationId() { return createdByInvitationId; }
    public void setCreatedByInvitationId(UUID createdByInvitationId) { this.createdByInvitationId = createdByInvitationId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void touch() { this.updatedAt = Instant.now(); }
}
