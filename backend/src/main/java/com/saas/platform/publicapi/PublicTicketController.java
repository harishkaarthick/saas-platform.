package com.saas.platform.publicapi;

import com.saas.platform.apikey.ApiKey;
import com.saas.platform.apikey.ApiKeyAuthenticationFilter;
import com.saas.platform.apikey.ApiKeyRepository;
import com.saas.platform.ticket.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tickets")
public class PublicTicketController {

    private final TicketService ticketService;
    private final ApiKeyRepository apiKeyRepository;

    public PublicTicketController(TicketService ticketService, ApiKeyRepository apiKeyRepository) {
        this.ticketService = ticketService;
        this.apiKeyRepository = apiKeyRepository;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('SCOPE_tickets:write')")
    public ResponseEntity<TicketResponse> createTicket(
            @Valid @RequestBody CreateTicketRequest request,
            @AuthenticationPrincipal ApiKeyAuthenticationFilter.ApiKeyPrincipal principal) {

        ApiKey apiKey = apiKeyRepository.findByIdAndTenantId(principal.keyId(), principal.tenantId())
            .orElseThrow(() -> new IllegalArgumentException("Unknown API key"));
        Ticket ticket = ticketService.createTicket(
            apiKey.getTenant(),
            apiKey.getCreatedBy(),
            request.title(),
            request.description(),
            request.priority() == null ? TicketPriority.MEDIUM : request.priority(),
            null,
            "API",
            "Support",
            request.customerEmail(),
            request.customerEmail(),
            apiKey.getTenant().getName(),
            ""
        );

        return ResponseEntity.status(HttpStatus.CREATED)
            .body(new TicketResponse(ticket.getId(), ticket.getTitle(), ticket.getStatus().name(), ticket.getPriority().name()));
    }

    @GetMapping("/{ticketId}")
    @PreAuthorize("hasAuthority('SCOPE_tickets:read')")
    public ResponseEntity<TicketResponse> getTicket(
            @PathVariable UUID ticketId,
            @AuthenticationPrincipal ApiKeyAuthenticationFilter.ApiKeyPrincipal principal) {

        return ticketService.findByIdAndTenant(ticketId, principal.tenantId())
            .map(t -> ResponseEntity.ok(new TicketResponse(t.getId(), t.getTitle(), t.getStatus().name(), t.getPriority().name())))
            .orElse(ResponseEntity.notFound().build());
    }

    public record CreateTicketRequest(
        @NotBlank @Size(max = 255) String title,
        @NotBlank @Size(max = 5000) String description,
        TicketPriority priority,
        @NotBlank String customerEmail
    ) {}

    public record TicketResponse(UUID id, String title, String status, String priority) {}
}
