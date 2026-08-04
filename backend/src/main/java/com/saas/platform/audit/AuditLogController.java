package com.saas.platform.audit;

import com.saas.platform.audit.AuditLogDtos.AuditLogResponse;
import com.saas.platform.audit.AuditLogDtos.AuditStatistics;
import com.saas.platform.audit.AuditLogDtos.TimelineBucket;
import com.saas.platform.audit.AuditLogService.AuditLogFilter;
import com.saas.platform.audit.AuditLogService.ExportedAuditLogs;
import com.saas.platform.tenant.TenantContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping({"/api/v1/audit-logs", "/api/audit-logs"})
@PreAuthorize("hasAnyRole('SUPER_ADMIN','SECURITY_ADMIN','OWNER','ADMIN')")
public class AuditLogController {
    private final AuditLogService auditLogService;

    public AuditLogController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @GetMapping
    public ResponseEntity<Page<AuditLogResponse>> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant toDate,
            @RequestParam(required = false) String tenant,
            @RequestParam(required = false) String httpMethod,
            @RequestParam(required = false) String browser,
            @RequestParam(required = false) String operatingSystem,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            Pageable pageable) {
        return ResponseEntity.ok(auditLogService.search(filter(search, actor, role, action, entityType, status,
            first(fromDate, from), first(toDate, to), tenant, httpMethod, browser, operatingSystem), pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AuditLogResponse> get(@PathVariable UUID id) {
        return ResponseEntity.ok(auditLogService.get(id));
    }

    @GetMapping("/timeline")
    public ResponseEntity<List<TimelineBucket>> timeline(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant toDate,
            @RequestParam(required = false) String tenant,
            @RequestParam(required = false) String httpMethod,
            @RequestParam(required = false) String browser,
            @RequestParam(required = false) String operatingSystem) {
        return ResponseEntity.ok(auditLogService.timeline(filter(search, actor, role, action, entityType, status,
            fromDate, toDate, tenant, httpMethod, browser, operatingSystem)));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(defaultValue = "csv") String format,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant toDate,
            @RequestParam(required = false) String tenant,
            @RequestParam(required = false) String httpMethod,
            @RequestParam(required = false) String browser,
            @RequestParam(required = false) String operatingSystem) {
        ExportedAuditLogs export = auditLogService.export(filter(search, actor, role, action, entityType, status,
            fromDate, toDate, tenant, httpMethod, browser, operatingSystem), format);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(export.contentType()))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(export.fileName()).build().toString())
            .body(export.bytes());
    }

    @GetMapping("/statistics")
    public ResponseEntity<AuditStatistics> statistics() {
        return ResponseEntity.ok(auditLogService.statistics(TenantContext.getCurrentTenant()));
    }

    private AuditLogFilter filter(String search, String actor, String role, String action, String entityType, String status,
                                  Instant fromDate, Instant toDate, String tenant, String httpMethod, String browser,
                                  String operatingSystem) {
        return new AuditLogFilter(search, actor, role, action, entityType, status, fromDate, toDate,
            tenant == null || tenant.isBlank() ? TenantContext.getCurrentTenant() : tenant, httpMethod, browser, operatingSystem);
    }

    private Instant first(Instant preferred, Instant fallback) {
        return preferred == null ? fallback : preferred;
    }
}
