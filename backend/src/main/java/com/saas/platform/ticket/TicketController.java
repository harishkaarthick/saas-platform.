package com.saas.platform.ticket;

import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.audit.Audited;
import com.saas.platform.tenant.Tenant;
import com.saas.platform.tenant.TenantContext;
import com.saas.platform.tenant.TenantRepository;
import com.saas.platform.user.User;
import com.saas.platform.user.UserRepository;
import com.saas.platform.user.UserStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService ticketService;
    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;

    public TicketController(TicketService ticketService,
                           TenantRepository tenantRepository,
                           UserRepository userRepository) {
        this.ticketService = ticketService;
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
    }

    @PostMapping
    @Audited(action = "CREATE_TICKET", category = "SUPPORT", entityType = "Ticket")
    public ResponseEntity<TicketResponse> createTicket(
            @Valid @RequestBody CreateTicketRequest request,
            @AuthenticationPrincipal JwtAuthentication principal) {
        Tenant tenant = tenantRepository.findById(principal.tenantId())
            .orElseThrow(() -> new IllegalArgumentException("Unknown tenant"));
        User creator = userRepository.findById(principal.userId())
            .orElseThrow(() -> new IllegalArgumentException("Unknown user"));

        Ticket ticket = ticketService.createTicket(
            tenant, creator, request.title(), request.description(), request.priority(), null,
            request.category(), request.department(), request.customerName(), request.customerEmail(),
            request.organizationName(), request.tags());

        return ResponseEntity.status(HttpStatus.CREATED).body(TicketResponse.from(ticket));
    }

    @GetMapping
    public ResponseEntity<Page<TicketResponse>> listTickets(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) TicketStatus status,
            @RequestParam(required = false) TicketPriority priority,
            @RequestParam(required = false) UUID assignedTo,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String organization,
            @RequestParam(required = false) Boolean hasAttachment,
            @RequestParam(required = false) Boolean overdue,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            Pageable pageable) {
        String tenantId = TenantContext.getCurrentTenant();
        Page<Ticket> tickets = ticketService.searchTickets(tenantId, q, status, priority, assignedTo, category, department,
            organization, hasAttachment, overdue, from, to, pageable);
        return ResponseEntity.ok(tickets.map(TicketResponse::from));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TicketResponse> getTicket(@PathVariable UUID id) {
        String tenantId = TenantContext.getCurrentTenant();
        return ticketService.findByIdAndTenant(id, tenantId)
            .map(t -> ResponseEntity.ok(TicketResponse.from(t)))
            .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/{id}/messages")
    @Audited(action = "ADD_TICKET_MESSAGE", category = "SUPPORT", entityType = "Ticket")
    public ResponseEntity<TicketMessageResponse> addMessage(
            @PathVariable UUID id,
            @Valid @RequestBody CreateMessageRequest request,
            @AuthenticationPrincipal JwtAuthentication principal) {
        User creator = userRepository.findById(principal.userId())
            .orElseThrow(() -> new IllegalArgumentException("Unknown user"));
        TicketMessage message = ticketService.addMessage(
            id,
            creator,
            request.content(),
            request.senderType() == null ? TicketMessageSenderType.AGENT : request.senderType(),
            request.internal()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(TicketMessageResponse.from(message));
    }

    @PostMapping("/{id}/reply")
    @Audited(action = "REPLY_TO_TICKET", category = "SUPPORT", entityType = "Ticket")
    public ResponseEntity<TicketMessageResponse> reply(
            @PathVariable UUID id,
            @Valid @RequestBody ReplyRequest request,
            @AuthenticationPrincipal JwtAuthentication principal) {
        User creator = userRepository.findById(principal.userId())
            .orElseThrow(() -> new IllegalArgumentException("Unknown user"));
        TicketMessage message = ticketService.addMessage(id, creator, request.content(), TicketMessageSenderType.AGENT, false);
        return ResponseEntity.status(HttpStatus.CREATED).body(TicketMessageResponse.from(message));
    }

    @PostMapping("/{id}/internal-note")
    @Audited(action = "ADD_INTERNAL_NOTE", category = "SUPPORT", entityType = "Ticket")
    public ResponseEntity<TicketMessageResponse> internalNote(
            @PathVariable UUID id,
            @Valid @RequestBody ReplyRequest request,
            @AuthenticationPrincipal JwtAuthentication principal) {
        User creator = userRepository.findById(principal.userId())
            .orElseThrow(() -> new IllegalArgumentException("Unknown user"));
        TicketMessage message = ticketService.addMessage(id, creator, request.content(), TicketMessageSenderType.AGENT, true);
        return ResponseEntity.status(HttpStatus.CREATED).body(TicketMessageResponse.from(message));
    }

    @GetMapping("/{id}/messages")
    public ResponseEntity<java.util.List<TicketMessageResponse>> listMessages(@PathVariable UUID id) {
        return ResponseEntity.ok(ticketService.listMessages(id).stream()
            .map(TicketMessageResponse::from)
            .toList());
    }

    @PatchMapping("/{id}/status")
    @Audited(action = "UPDATE_TICKET_STATUS", category = "SUPPORT", entityType = "Ticket")
    public ResponseEntity<TicketResponse> updateStatus(
            @PathVariable UUID id,
            @RequestBody UpdateStatusRequest request,
            @AuthenticationPrincipal JwtAuthentication principal) {
        User actor = userRepository.findById(principal.userId()).orElse(null);
        Ticket ticket = ticketService.updateStatus(id, request.status(), actor);
        return ResponseEntity.ok(TicketResponse.from(ticket));
    }

    @PatchMapping("/{id}/priority")
    @Audited(action = "UPDATE_TICKET_PRIORITY", category = "SUPPORT", entityType = "Ticket")
    public ResponseEntity<TicketResponse> updatePriority(
            @PathVariable UUID id,
            @RequestBody UpdatePriorityRequest request,
            @AuthenticationPrincipal JwtAuthentication principal) {
        User actor = userRepository.findById(principal.userId()).orElse(null);
        Ticket ticket = ticketService.updatePriority(id, request.priority(), actor);
        return ResponseEntity.ok(TicketResponse.from(ticket));
    }

    @PatchMapping("/{id}/assign")
    @Audited(action = "ASSIGN_TICKET", category = "SUPPORT", entityType = "Ticket")
    public ResponseEntity<TicketResponse> assign(
            @PathVariable UUID id,
            @RequestBody AssignTicketRequest request,
            @AuthenticationPrincipal JwtAuthentication principal) {
        User actor = userRepository.findById(principal.userId()).orElse(null);
        User agent = userRepository.findById(request.agentId())
            .orElseThrow(() -> new IllegalArgumentException("Unknown agent"));
        Ticket ticket = ticketService.assignTicket(id, agent, actor);
        return ResponseEntity.ok(TicketResponse.from(ticket));
    }

    @PostMapping("/{id}/actions/{action}")
    @Audited(action = "RUN_TICKET_ACTION", category = "SUPPORT", entityType = "Ticket")
    public ResponseEntity<TicketResponse> statusAction(
            @PathVariable UUID id,
            @PathVariable String action,
            @AuthenticationPrincipal JwtAuthentication principal) {
        User actor = userRepository.findById(principal.userId()).orElse(null);
        TicketStatus status = switch (action) {
            case "start-working" -> TicketStatus.IN_PROGRESS;
            case "put-on-hold" -> TicketStatus.ON_HOLD;
            case "request-customer-reply" -> TicketStatus.WAITING_FOR_CUSTOMER;
            case "resolve" -> TicketStatus.RESOLVED;
            case "close" -> TicketStatus.CLOSED;
            case "reopen" -> TicketStatus.REOPENED;
            default -> throw new IllegalArgumentException("Unknown ticket action");
        };
        return ResponseEntity.ok(TicketResponse.from(ticketService.updateStatus(id, status, actor)));
    }

    @PostMapping("/{id}/merge")
    @Audited(action = "MERGE_TICKET", category = "SUPPORT", entityType = "Ticket")
    public ResponseEntity<TicketResponse> merge(
            @PathVariable UUID id,
            @RequestBody MergeTicketRequest request,
            @AuthenticationPrincipal JwtAuthentication principal) {
        User actor = userRepository.findById(principal.userId()).orElse(null);
        return ResponseEntity.ok(TicketResponse.from(ticketService.mergeTicket(id, request.targetTicketId(), actor)));
    }

    @PostMapping("/bulk")
    @Audited(action = "BULK_TICKET_ACTION", category = "SUPPORT", entityType = "Ticket")
    public ResponseEntity<List<TicketResponse>> bulk(
            @RequestBody BulkTicketRequest request,
            @AuthenticationPrincipal JwtAuthentication principal) {
        User actor = userRepository.findById(principal.userId()).orElse(null);
        List<Ticket> tickets = switch (request.action()) {
            case "status" -> ticketService.bulkStatus(request.ticketIds(), request.status(), actor);
            case "priority" -> ticketService.bulkPriority(request.ticketIds(), request.priority(), actor);
            case "assign" -> {
                User agent = userRepository.findById(request.agentId())
                    .orElseThrow(() -> new IllegalArgumentException("Unknown agent"));
                yield ticketService.bulkAssign(request.ticketIds(), agent, actor);
            }
            case "delete" -> {
                ticketService.bulkDelete(request.ticketIds(), actor);
                yield List.of();
            }
            default -> throw new IllegalArgumentException("Unknown bulk action");
        };
        return ResponseEntity.ok(tickets.stream().map(TicketResponse::from).toList());
    }

    @GetMapping("/{id}/activities")
    public ResponseEntity<List<TicketActivityResponse>> listActivities(@PathVariable UUID id) {
        return ResponseEntity.ok(ticketService.listActivities(id).stream().map(TicketActivityResponse::from).toList());
    }

    @GetMapping("/agents")
    public ResponseEntity<List<AgentResponse>> listAgents(@AuthenticationPrincipal JwtAuthentication principal) {
        return ResponseEntity.ok(userRepository.findByTenantIdAndStatus(principal.tenantId(), UserStatus.ACTIVE).stream()
            .filter(user -> user.getRole().name().equals("AGENT") || user.getRole().name().equals("ADMIN") || user.getRole().name().equals("OWNER"))
            .map(user -> new AgentResponse(user.getId(), displayName(user), user.getEmail(), (int) ticketService.activeWorkload(user)))
            .toList());
    }

    @DeleteMapping("/{id}")
    @Audited(action = "DELETE_TICKET", category = "SUPPORT", entityType = "Ticket")
    public ResponseEntity<Void> deleteTicket(@PathVariable UUID id, @AuthenticationPrincipal JwtAuthentication principal) {
        User actor = userRepository.findById(principal.userId()).orElse(null);
        ticketService.softDelete(id, actor);
        return ResponseEntity.noContent().build();
    }

    public record CreateTicketRequest(
        @NotBlank @Size(max = 500) String title,
        @NotBlank String description,
        @NotNull TicketPriority priority,
        String category,
        String department,
        String customerName,
        String customerEmail,
        String organizationName,
        String tags
    ) {}

    public record UpdateStatusRequest(@NotNull TicketStatus status) {}
    public record UpdatePriorityRequest(@NotNull TicketPriority priority) {}
    public record AssignTicketRequest(@NotNull UUID agentId) {}
    public record MergeTicketRequest(@NotNull UUID targetTicketId) {}
    public record ReplyRequest(@NotBlank String content) {}
    public record BulkTicketRequest(@NotNull List<UUID> ticketIds, @NotBlank String action, TicketStatus status, TicketPriority priority, UUID agentId) {}

    public record TicketResponse(
        UUID id,
        String title,
        String description,
        String status,
        String priority,
        String category,
        String department,
        String customerName,
        String customerEmail,
        String organizationName,
        String assignedAgentName,
        UUID assignedAgentId,
        int commentCount,
        int attachmentCount,
        boolean unread,
        String tags,
        Instant createdAt,
        Instant updatedAt,
        Instant resolvedAt,
        Instant responseDueAt,
        Instant resolutionDueAt
    ) {
        static TicketResponse from(Ticket ticket) {
            return new TicketResponse(
                ticket.getId(),
                ticket.getTitle(),
                ticket.getDescription(),
                ticket.getStatus().name(),
                ticket.getPriority().name(),
                ticket.getCategory(),
                ticket.getDepartment(),
                ticket.getCustomerName(),
                ticket.getCustomerEmail(),
                ticket.getOrganizationName(),
                ticket.getAssignedTo() == null ? null : displayName(ticket.getAssignedTo()),
                ticket.getAssignedTo() == null ? null : ticket.getAssignedTo().getId(),
                ticket.getCommentCount(),
                ticket.getAttachmentCount(),
                ticket.isUnread(),
                ticket.getTags(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt(),
                ticket.getResolvedAt(),
                ticket.getResponseDueAt(),
                ticket.getResolutionDueAt()
            );
        }
    }

    public record CreateMessageRequest(
        @NotBlank String content,
        TicketMessageSenderType senderType,
        boolean internal
    ) {}

    public record TicketMessageResponse(UUID id, UUID ticketId, String senderType, String content, boolean internal, java.time.Instant createdAt) {
        static TicketMessageResponse from(TicketMessage message) {
            return new TicketMessageResponse(
                message.getId(),
                message.getTicket().getId(),
                message.getSenderType().name(),
                message.getContent(),
                message.isInternal(),
                message.getCreatedAt()
            );
        }
    }

    public record TicketActivityResponse(UUID id, String action, String description, String actorName, Instant createdAt) {
        static TicketActivityResponse from(TicketActivity activity) {
            return new TicketActivityResponse(
                activity.getId(),
                activity.getAction(),
                activity.getDescription(),
                activity.getActor() == null ? "System" : displayName(activity.getActor()),
                activity.getCreatedAt()
            );
        }
    }

    public record AgentResponse(UUID id, String name, String email, int activeTickets) {}

    private static String displayName(User user) {
        String name = ((user.getFirstName() == null ? "" : user.getFirstName()) + " " + (user.getLastName() == null ? "" : user.getLastName())).trim();
        return name.isBlank() ? user.getEmail() : name;
    }
}
