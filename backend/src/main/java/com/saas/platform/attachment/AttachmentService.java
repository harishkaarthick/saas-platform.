package com.saas.platform.attachment;

import com.saas.platform.tenant.TenantContext;
import com.saas.platform.ticket.Ticket;
import com.saas.platform.ticket.TicketActivity;
import com.saas.platform.ticket.TicketActivityRepository;
import com.saas.platform.ticket.TicketRepository;
import com.saas.platform.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional
public class AttachmentService {
    private static final long MAX_SIZE_BYTES = 25L * 1024L * 1024L;
    private static final Set<String> ALLOWED_TYPES = Set.of(
        "image/png", "image/jpeg", "image/gif", "image/webp", "application/pdf",
        "application/zip", "application/x-zip-compressed", "text/plain", "application/octet-stream"
    );

    private final AttachmentRepository attachmentRepository;
    private final TicketRepository ticketRepository;
    private final TicketActivityRepository ticketActivityRepository;

    public AttachmentService(AttachmentRepository attachmentRepository, TicketRepository ticketRepository,
                             TicketActivityRepository ticketActivityRepository) {
        this.attachmentRepository = attachmentRepository;
        this.ticketRepository = ticketRepository;
        this.ticketActivityRepository = ticketActivityRepository;
    }

    public Attachment upload(UUID ticketId, MultipartFile file, User actor) {
        String tenantId = TenantContext.getCurrentTenant();
        Ticket ticket = ticketRepository.findByIdAndTenantId(ticketId, tenantId)
            .orElseThrow(() -> new IllegalArgumentException("Ticket not found"));
        validate(file);
        try {
            Attachment attachment = new Attachment();
            attachment.setTenant(ticket.getTenant());
            attachment.setTicket(ticket);
            attachment.setCreatedBy(actor);
            attachment.setFileName(file.getOriginalFilename() == null ? "attachment" : file.getOriginalFilename());
            attachment.setFileType(file.getContentType() == null ? "application/octet-stream" : file.getContentType());
            attachment.setFileSize(file.getSize());
            attachment.setS3Bucket("database");
            attachment.setS3Key("tickets/" + ticketId + "/" + UUID.randomUUID() + "/" + attachment.getFileName());
            attachment.setFileData(file.getBytes());
            Attachment saved = attachmentRepository.save(attachment);
            ticket.setAttachmentCount(ticket.getAttachmentCount() + 1);
            ticket.setUpdatedAt(Instant.now());
            record(ticket, actor, "ATTACHMENT_UPLOADED", "Uploaded " + saved.getFileName());
            return saved;
        } catch (IOException e) {
            throw new IllegalArgumentException("Unable to read uploaded file");
        }
    }

    @Transactional(readOnly = true)
    public List<Attachment> list(UUID ticketId) {
        String tenantId = TenantContext.getCurrentTenant();
        ticketRepository.findByIdAndTenantId(ticketId, tenantId)
            .orElseThrow(() -> new IllegalArgumentException("Ticket not found"));
        return attachmentRepository.findByTicketIdOrderByCreatedAtAsc(ticketId);
    }

    @Transactional(readOnly = true)
    public Attachment get(UUID id) {
        return attachmentRepository.findByIdAndTenantId(id, TenantContext.getCurrentTenant())
            .orElseThrow(() -> new IllegalArgumentException("Attachment not found"));
    }

    private void validate(MultipartFile file) {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("Attachment cannot be empty");
        }
        if (file.getSize() > MAX_SIZE_BYTES) {
            throw new IllegalArgumentException("Attachment exceeds 25MB");
        }
        String type = file.getContentType() == null ? "application/octet-stream" : file.getContentType();
        if (!ALLOWED_TYPES.contains(type) && !isLogFile(file.getOriginalFilename())) {
            throw new IllegalArgumentException("Unsupported attachment type");
        }
    }

    private boolean isLogFile(String fileName) {
        return fileName != null && fileName.toLowerCase().endsWith(".log");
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
}
