package com.saas.platform.attachment;

import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.user.User;
import com.saas.platform.user.UserRepository;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/tickets/{ticketId}/attachments")
public class AttachmentController {
    private final AttachmentService attachmentService;
    private final UserRepository userRepository;

    public AttachmentController(AttachmentService attachmentService, UserRepository userRepository) {
        this.attachmentService = attachmentService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public ResponseEntity<List<AttachmentResponse>> list(@PathVariable UUID ticketId) {
        return ResponseEntity.ok(attachmentService.list(ticketId).stream().map(AttachmentResponse::from).toList());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AttachmentResponse> upload(@PathVariable UUID ticketId, @RequestPart("file") MultipartFile file,
                                                     @AuthenticationPrincipal JwtAuthentication principal) {
        User actor = userRepository.findById(principal.userId())
            .orElseThrow(() -> new IllegalArgumentException("Unknown user"));
        return ResponseEntity.ok(AttachmentResponse.from(attachmentService.upload(ticketId, file, actor)));
    }

    @GetMapping("/{attachmentId}/download")
    public ResponseEntity<byte[]> download(@PathVariable UUID attachmentId) {
        Attachment attachment = attachmentService.get(attachmentId);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(attachment.getFileType()))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(attachment.getFileName()).build().toString())
            .body(attachment.getFileData());
    }

    public record AttachmentResponse(UUID id, String fileName, String fileType, Long fileSize, Instant createdAt, String downloadUrl) {
        static AttachmentResponse from(Attachment attachment) {
            return new AttachmentResponse(
                attachment.getId(),
                attachment.getFileName(),
                attachment.getFileType(),
                attachment.getFileSize(),
                attachment.getCreatedAt(),
                "/api/tickets/" + attachment.getTicket().getId() + "/attachments/" + attachment.getId() + "/download"
            );
        }
    }
}
