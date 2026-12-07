package com.saas.platform.ticket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saas.platform.outbox.OutboxEvent;
import com.saas.platform.outbox.OutboxRepository;
import com.saas.platform.attachment.Attachment;
import com.saas.platform.attachment.AttachmentRepository;
import com.saas.platform.tenant.Tenant;
import com.saas.platform.tenant.TenantContext;
import com.saas.platform.user.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.List;

@Service
@Transactional
public class TicketService {

    private final TicketRepository ticketRepository;
    private final TicketMessageRepository ticketMessageRepository;
    private final TicketActivityRepository ticketActivityRepository;
    private final AttachmentRepository attachmentRepository;
    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;
    private static final Map<TicketStatus, EnumSet<TicketStatus>> ALLOWED_TRANSITIONS = new EnumMap<>(TicketStatus.class);

    static {
        ALLOWED_TRANSITIONS.put(TicketStatus.NEW, EnumSet.of(TicketStatus.OPEN, TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_CUSTOMER, TicketStatus.ON_HOLD, TicketStatus.RESOLVED));
        ALLOWED_TRANSITIONS.put(TicketStatus.OPEN, EnumSet.of(TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_CUSTOMER, TicketStatus.ON_HOLD, TicketStatus.RESOLVED));
        ALLOWED_TRANSITIONS.put(TicketStatus.ASSIGNED, EnumSet.of(TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_CUSTOMER, TicketStatus.ON_HOLD, TicketStatus.RESOLVED));
        ALLOWED_TRANSITIONS.put(TicketStatus.IN_PROGRESS, EnumSet.of(TicketStatus.WAITING_FOR_CUSTOMER, TicketStatus.RESOLVED, TicketStatus.ON_HOLD));
        ALLOWED_TRANSITIONS.put(TicketStatus.WAITING_FOR_CUSTOMER, EnumSet.of(TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, TicketStatus.ON_HOLD));
        ALLOWED_TRANSITIONS.put(TicketStatus.RESOLVED, EnumSet.of(TicketStatus.CLOSED, TicketStatus.REOPENED));
        ALLOWED_TRANSITIONS.put(TicketStatus.CLOSED, EnumSet.of(TicketStatus.REOPENED));
        ALLOWED_TRANSITIONS.put(TicketStatus.ON_HOLD, EnumSet.of(TicketStatus.OPEN, TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_CUSTOMER, TicketStatus.RESOLVED));
        ALLOWED_TRANSITIONS.put(TicketStatus.REOPENED, EnumSet.of(TicketStatus.OPEN, TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_CUSTOMER, TicketStatus.ON_HOLD, TicketStatus.RESOLVED));
    }

    public TicketService(TicketRepository ticketRepository, TicketMessageRepository ticketMessageRepository,
                         TicketActivityRepository ticketActivityRepository, AttachmentRepository attachmentRepository,
                         OutboxRepository outboxRepository, ObjectMapper objectMapper) {
        this.ticketRepository = ticketRepository;
        this.ticketMessageRepository = ticketMessageRepository;
        this.ticketActivityRepository = ticketActivityRepository;
        this.attachmentRepository = attachmentRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    public TicketMessage addMessage(UUID ticketId, User creator, String content,
                                    TicketMessageSenderType senderType, boolean internal) {
        String tenantId = TenantContext.getCurrentTenant();
        Ticket ticket = ticketRepository.findByIdAndTenantId(ticketId, tenantId)
            .orElseThrow(() -> new IllegalArgumentException("Ticket not found"));

        TicketMessage message = new TicketMessage();
        message.setTenant(ticket.getTenant());
        message.setTicket(ticket);
        message.setCreatedBy(creator);
        message.setContent(content);
        message.setSenderType(senderType);
        message.setInternal(internal);
        TicketMessage saved = ticketMessageRepository.save(message);
        ticket.setCommentCount(ticket.getCommentCount() + 1);
        ticket.setUnread(senderType == TicketMessageSenderType.CUSTOMER);
        touch(ticket);
        record(ticket, creator, internal ? "INTERNAL_NOTE_ADDED" : senderType.name() + "_REPLIED",
            internal ? "Internal note added" : senderType.name().replace('_', ' ') + " reply added");
        enqueueWebhookEvent(ticket, "ticket.updated");
        return saved;
    }

    @Transactional(readOnly = true)
    public java.util.List<TicketMessage> listMessages(UUID ticketId) {
        String tenantId = TenantContext.getCurrentTenant();
        ticketRepository.findByIdAndTenantId(ticketId, tenantId)
            .orElseThrow(() -> new IllegalArgumentException("Ticket not found"));
        return ticketMessageRepository.findByTicketIdOrderByCreatedAtAsc(ticketId);
    }

    public Ticket createTicket(Tenant tenant, User creator, String title, String description,
                               TicketPriority priority, String sentiment) {
        return createTicket(tenant, creator, title, description, priority, sentiment, null, null, null, null, null, null);
    }

    public Ticket createTicket(Tenant tenant, User creator, String title, String description,
                               TicketPriority priority, String sentiment, String category, String department,
                               String customerName, String customerEmail, String organizationName, String tags) {
        Ticket ticket = new Ticket();
        ticket.setTenant(tenant);
        ticket.setCreatedBy(creator);
        ticket.setTitle(title);
        ticket.setDescription(description);
        ticket.setPriority(priority);
        ticket.setSentiment(sentiment);
        ticket.setCategory(defaultText(category, "General"));
        ticket.setDepartment(defaultText(department, "Support"));
        ticket.setCustomerName(defaultText(customerName, creator.getFirstName() == null ? creator.getEmail() : creator.getFirstName()));
        ticket.setCustomerEmail(defaultText(customerEmail, creator.getEmail()));
        ticket.setOrganizationName(defaultText(organizationName, tenant.getName()));
        ticket.setTags(defaultText(tags, ""));
        ticket.setResponseDueAt(Instant.now().plus(priority == TicketPriority.URGENT ? 2 : 8, ChronoUnit.HOURS));
        ticket.setResolutionDueAt(Instant.now().plus(priority == TicketPriority.URGENT ? 1 : 3, ChronoUnit.DAYS));
        Ticket saved = ticketRepository.save(ticket);
        record(saved, creator, "TICKET_CREATED", "Ticket created with " + saved.getPriority().name() + " priority");
        enqueueWebhookEvent(saved, "ticket.created");
        return saved;
    }

    @Transactional(readOnly = true)
    public Page<Ticket> listTickets(String tenantId, Pageable pageable) {
        return ticketRepository.findByTenantId(tenantId, pageable);
    }

    @Transactional(readOnly = true)
    public Page<Ticket> searchTickets(String tenantId, String q, TicketStatus status, TicketPriority priority, UUID assignedTo,
                                      String category, String department, String organization, Boolean hasAttachment,
                                      Boolean overdue, Instant from, Instant to, Pageable pageable) {
        return ticketRepository.search(tenantId, blankToNull(q), status, priority, assignedTo, blankToNull(category),
            blankToNull(department), blankToNull(organization), hasAttachment, overdue, from, to, pageable);
    }

    @Transactional(readOnly = true)
    public Optional<Ticket> findByIdAndTenant(UUID id, String tenantId) {
        return ticketRepository.findByIdAndTenantId(id, tenantId);
    }

    public Ticket updateStatus(UUID ticketId, TicketStatus newStatus, User actor) {
        String tenantId = TenantContext.getCurrentTenant();
        Ticket ticket = ticketRepository.findByIdAndTenantId(ticketId, tenantId)
            .orElseThrow(() -> new IllegalArgumentException("Ticket not found"));
        TicketStatus oldStatus = ticket.getStatus();
        validateTransition(oldStatus, newStatus);
        ticket.setStatus(newStatus);
        if (newStatus == TicketStatus.RESOLVED) {
            ticket.setResolvedAt(Instant.now());
        }
        if (newStatus == TicketStatus.REOPENED) {
            ticket.setResolvedAt(null);
        }
        touch(ticket);
        record(ticket, actor, "STATUS_CHANGED", "Status changed from " + oldStatus + " to " + newStatus);
        Ticket saved = ticketRepository.save(ticket);
        enqueueWebhookEvent(saved, "ticket.updated");
        return saved;
    }

    public Ticket updateStatus(UUID ticketId, TicketStatus newStatus) {
        return updateStatus(ticketId, newStatus, null);
    }

    public Ticket assignTicket(UUID ticketId, User agent, User actor) {
        String tenantId = TenantContext.getCurrentTenant();
        Ticket ticket = ticketRepository.findByIdAndTenantId(ticketId, tenantId)
            .orElseThrow(() -> new IllegalArgumentException("Ticket not found"));
        ticket.setAssignedTo(agent);
        if (ticket.getStatus() == TicketStatus.OPEN || ticket.getStatus() == TicketStatus.NEW || ticket.getStatus() == TicketStatus.REOPENED) {
            ticket.setStatus(TicketStatus.ASSIGNED);
        }
        touch(ticket);
        record(ticket, actor, "ASSIGNED_AGENT", "Assigned to " + displayName(agent));
        Ticket saved = ticketRepository.save(ticket);
        enqueueWebhookEvent(saved, "ticket.updated");
        return saved;
    }

    public Ticket updatePriority(UUID ticketId, TicketPriority priority, User actor) {
        String tenantId = TenantContext.getCurrentTenant();
        Ticket ticket = ticketRepository.findByIdAndTenantId(ticketId, tenantId)
            .orElseThrow(() -> new IllegalArgumentException("Ticket not found"));
        TicketPriority oldPriority = ticket.getPriority();
        ticket.setPriority(priority);
        touch(ticket);
        record(ticket, actor, "PRIORITY_CHANGED", "Priority changed from " + oldPriority + " to " + priority);
        Ticket saved = ticketRepository.save(ticket);
        enqueueWebhookEvent(saved, "ticket.updated");
        return saved;
    }

    public List<Ticket> bulkStatus(List<UUID> ticketIds, TicketStatus status, User actor) {
        return ticketIds.stream().map(id -> updateStatus(id, status, actor)).toList();
    }

    public List<Ticket> bulkPriority(List<UUID> ticketIds, TicketPriority priority, User actor) {
        return ticketIds.stream().map(id -> updatePriority(id, priority, actor)).toList();
    }

    public List<Ticket> bulkAssign(List<UUID> ticketIds, User agent, User actor) {
        return ticketIds.stream().map(id -> assignTicket(id, agent, actor)).toList();
    }

    public void bulkDelete(List<UUID> ticketIds, User actor) {
        ticketIds.forEach(id -> softDelete(id, actor));
    }

    public long activeWorkload(User agent) {
        return ticketRepository.countByAssignedToIdAndTenantIdAndDeletedAtIsNullAndStatusNot(
            agent.getId(), TenantContext.getCurrentTenant(), TicketStatus.CLOSED);
    }

    public void softDelete(UUID ticketId, User actor) {
        String tenantId = TenantContext.getCurrentTenant();
        Ticket ticket = ticketRepository.findByIdAndTenantId(ticketId, tenantId)
            .orElseThrow(() -> new IllegalArgumentException("Ticket not found"));
        ticket.setDeletedAt(Instant.now());
        touch(ticket);
        record(ticket, actor, "TICKET_DELETED", "Ticket moved to deleted state");
        ticketRepository.save(ticket);
    }

    public Ticket mergeTicket(UUID sourceTicketId, UUID targetTicketId, User actor) {
        if (sourceTicketId.equals(targetTicketId)) {
            throw new IllegalArgumentException("Source and target tickets must be different");
        }
        String tenantId = TenantContext.getCurrentTenant();
        Ticket source = ticketRepository.findByIdAndTenantId(sourceTicketId, tenantId)
            .orElseThrow(() -> new IllegalArgumentException("Source ticket not found"));
        Ticket target = ticketRepository.findByIdAndTenantId(targetTicketId, tenantId)
            .orElseThrow(() -> new IllegalArgumentException("Target ticket not found"));

        List<TicketMessage> messages = ticketMessageRepository.findByTicketIdOrderByCreatedAtAsc(sourceTicketId);
        messages.forEach(message -> message.setTicket(target));
        ticketMessageRepository.saveAll(messages);

        List<Attachment> attachments = attachmentRepository.findByTicketIdOrderByCreatedAtAsc(sourceTicketId);
        attachments.forEach(attachment -> attachment.setTicket(target));
        attachmentRepository.saveAll(attachments);

        target.setCommentCount(target.getCommentCount() + source.getCommentCount());
        target.setAttachmentCount(target.getAttachmentCount() + source.getAttachmentCount());
        target.setUnread(target.isUnread() || source.isUnread());
        touch(target);
        source.setDeletedAt(Instant.now());
        touch(source);
        record(target, actor, "TICKET_MERGED", "Merged ticket " + source.getId() + " into this ticket");
        record(source, actor, "TICKET_MERGED", "Merged into ticket " + target.getId());
        ticketRepository.save(source);
        return ticketRepository.save(target);
    }

    @Transactional(readOnly = true)
    public java.util.List<TicketActivity> listActivities(UUID ticketId) {
        String tenantId = TenantContext.getCurrentTenant();
        ticketRepository.findByIdAndTenantId(ticketId, tenantId)
            .orElseThrow(() -> new IllegalArgumentException("Ticket not found"));
        return ticketActivityRepository.findByTicketIdOrderByCreatedAtAsc(ticketId);
    }

    private void validateTransition(TicketStatus current, TicketStatus next) {
        if (current == next) return;
        if (!ALLOWED_TRANSITIONS.getOrDefault(current, EnumSet.noneOf(TicketStatus.class)).contains(next)) {
            throw new IllegalArgumentException("Invalid status transition from " + current + " to " + next);
        }
    }

    private void record(Ticket ticket, User actor, String action, String description) {
        TicketActivity activity = new TicketActivity();
        activity.setTenant(ticket.getTenant());
        activity.setTicket(ticket);
        activity.setActor(actor);
        activity.setAction(action);
        activity.setDescription(description);
        ticketActivityRepository.save(activity);
    }

    private void enqueueWebhookEvent(Ticket ticket, String eventType) {
        try {
            OutboxEvent event = new OutboxEvent();
            event.setTenantId(ticket.getTenant().getId());
            event.setAggregateType("TICKET");
            event.setAggregateId(ticket.getId().toString());
            event.setEventType(eventType);
            event.setPayload(objectMapper.writeValueAsString(Map.of("event", eventType, "ticketId", ticket.getId(),
                    "title", ticket.getTitle(), "status", ticket.getStatus().name(), "priority", ticket.getPriority().name())));
            outboxRepository.save(event);
        } catch (Exception e) {
            throw new IllegalStateException("Could not store ticket event", e);
        }
    }

    private void touch(Ticket ticket) {
        ticket.setUpdatedAt(Instant.now());
    }

    private String defaultText(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String displayName(User user) {
        String name = ((user.getFirstName() == null ? "" : user.getFirstName()) + " " + (user.getLastName() == null ? "" : user.getLastName())).trim();
        return name.isBlank() ? user.getEmail() : name;
    }
}
