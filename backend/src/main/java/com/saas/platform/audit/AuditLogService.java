package com.saas.platform.audit;

import com.saas.platform.audit.AuditLogDtos.ActivityPoint;
import com.saas.platform.audit.AuditLogDtos.ActorCount;
import com.saas.platform.audit.AuditLogDtos.AuditLogResponse;
import com.saas.platform.audit.AuditLogDtos.AuditStatistics;
import com.saas.platform.audit.AuditLogDtos.NameCount;
import com.saas.platform.audit.AuditLogDtos.TimelineBucket;
import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.tenant.TenantContext;
import com.saas.platform.user.User;
import com.saas.platform.user.UserRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

@Service
public class AuditLogService {
    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;

    public AuditLogService(AuditLogRepository auditLogRepository, UserRepository userRepository) {
        this.auditLogRepository = auditLogRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> search(AuditLogFilter filter, Pageable pageable) {
        return auditLogRepository.findAll(toSpec(filter), pageable).map(AuditLogResponse::from);
    }

    @Transactional(readOnly = true)
    public AuditLogResponse get(UUID id) {
        return AuditLogResponse.from(auditLogRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("Audit log not found")));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuditEvent event) {
        AuditLog log = new AuditLog();
        log.setTenantId(event.tenantId());
        log.setActorId(event.actorId());
        log.setActorName(event.actorName());
        log.setActorEmail(event.actorEmail());
        log.setActorRole(event.actorRole());
        log.setAction(event.action());
        log.setCategory(event.category());
        log.setEntityType(event.entityType());
        log.setEntityId(event.entityId());
        log.setEntityName(event.entityName());
        log.setEndpoint(event.endpoint());
        log.setHttpMethod(event.httpMethod());
        log.setRequestId(event.requestId());
        log.setIpAddress(event.ipAddress());
        log.setUserAgent(event.userAgent());
        log.setBrowser(event.browser());
        log.setOperatingSystem(event.operatingSystem());
        log.setDeviceType(event.deviceType());
        log.setOldValue(event.oldValue());
        log.setNewValue(event.newValue());
        log.setMetadata(event.metadata());
        log.setStatus(event.status());
        log.setFailureReason(event.failureReason());
        log.setExecutionTime(event.executionTime());
        auditLogRepository.save(log);
    }

    @Transactional(readOnly = true)
    public List<TimelineBucket> timeline(AuditLogFilter filter) {
        List<AuditLog> logs = auditLogRepository.findAll(toSpec(filter));
        Map<LocalDate, List<AuditLog>> byDay = new LinkedHashMap<>();
        logs.stream()
            .sorted(Comparator.comparing(AuditLog::getCreatedAt).reversed())
            .forEach(log -> byDay.computeIfAbsent(LocalDate.ofInstant(log.getCreatedAt(), ZoneOffset.UTC), day -> new ArrayList<>()).add(log));
        return byDay.entrySet().stream()
            .map(entry -> new TimelineBucket(
                timelineKey(entry.getKey()),
                entry.getKey().atStartOfDay().toInstant(ZoneOffset.UTC),
                entry.getValue().size(),
                mostCommonAction(entry.getValue())
            ))
            .toList();
    }

    @Transactional(readOnly = true)
    public AuditStatistics statistics(String tenantId) {
        Instant last30 = Instant.now().minus(30, ChronoUnit.DAYS);
        Instant today = LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);
        List<AuditLog> logs = auditLogRepository.findAll((root, query, cb) -> cb.and(
            cb.equal(root.get("tenantId"), tenantId),
            cb.greaterThanOrEqualTo(root.get("createdAt"), last30)
        ));
        List<ActivityPoint> graph = logs.stream()
            .collect(LinkedHashMap<LocalDate, List<AuditLog>>::new,
                (map, log) -> map.computeIfAbsent(LocalDate.ofInstant(log.getCreatedAt(), ZoneOffset.UTC), key -> new ArrayList<>()).add(log),
                Map::putAll)
            .entrySet().stream()
            .map(entry -> new ActivityPoint(
                entry.getKey().toString(),
                entry.getValue().size(),
                entry.getValue().stream().filter(log -> !"FAILED".equals(log.getStatus())).count(),
                entry.getValue().stream().filter(log -> "FAILED".equals(log.getStatus())).count()
            ))
            .toList();
        long failed = auditLogRepository.countByTenantIdAndStatusAndCreatedAtGreaterThanEqual(tenantId, "FAILED", last30);
        return new AuditStatistics(
            auditLogRepository.countByTenantIdAndCreatedAtGreaterThanEqual(tenantId, today),
            failed,
            auditLogRepository.mostActiveUsers(tenantId, last30).stream().limit(5)
                .map(row -> new ActorCount((UUID) row[2], (String) row[0], (String) row[1], (Long) row[3])).toList(),
            auditLogRepository.topActions(tenantId, last30).stream().limit(8)
                .map(row -> new NameCount((String) row[0], (Long) row[1])).toList(),
            graph,
            auditLogRepository.actionsByCategory(tenantId, last30).stream().limit(8)
                .map(row -> new NameCount((String) row[0], (Long) row[1])).toList(),
            logs.stream().filter(log -> "FAILED".equals(log.getStatus()) || "SECURITY".equals(log.getCategory())).count()
        );
    }

    @Transactional(readOnly = true)
    public ExportedAuditLogs export(AuditLogFilter filter, String format) {
        List<AuditLogResponse> logs = auditLogRepository.findAll(toSpec(filter)).stream().map(AuditLogResponse::from).toList();
        String normalized = format == null ? "csv" : format.toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "xlsx", "excel" -> new ExportedAuditLogs("audit-logs.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", excel(logs));
            case "pdf" -> new ExportedAuditLogs("audit-logs.pdf", "application/pdf", pdf(logs));
            default -> new ExportedAuditLogs("audit-logs.csv", "text/csv", csv(logs).getBytes(StandardCharsets.UTF_8));
        };
    }

    public AuditActor actorFrom(JwtAuthentication principal) {
        if (principal == null) return new AuditActor(null, "System", null, null);
        User user = userRepository.findById(principal.userId()).orElse(null);
        String name = user == null ? principal.email() : displayName(user);
        String role = user == null ? principal.role() : user.getRole().name();
        return new AuditActor(principal.userId(), name, principal.email(), role);
    }

    public static AuditRequestInfo requestInfo(HttpServletRequest request) {
        if (request == null) {
            return new AuditRequestInfo(null, null, null, null, null, null, null, null);
        }
        String userAgent = request.getHeader("User-Agent");
        return new AuditRequestInfo(
            request.getRequestURI(),
            request.getMethod(),
            firstPresent(request.getHeader("X-Request-ID"), request.getHeader("X-Correlation-ID"), UUID.randomUUID().toString()),
            clientIp(request),
            userAgent,
            browser(userAgent),
            operatingSystem(userAgent),
            deviceType(userAgent)
        );
    }

    private Specification<AuditLog> toSpec(AuditLogFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter.tenant() != null && !filter.tenant().isBlank()) predicates.add(cb.equal(root.get("tenantId"), filter.tenant()));
            if (filter.search() != null && !filter.search().isBlank()) {
                String like = "%" + filter.search().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("action")), like),
                    cb.like(cb.lower(root.get("entityType")), like),
                    cb.like(cb.lower(root.get("actorName")), like),
                    cb.like(cb.lower(root.get("actorEmail")), like),
                    cb.like(cb.lower(root.get("ipAddress")), like),
                    cb.like(cb.lower(root.get("requestId")), like)
                ));
            }
            if (filter.actor() != null && !filter.actor().isBlank()) {
                String actorLike = "%" + filter.actor().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("actorName")), actorLike),
                    cb.like(cb.lower(root.get("actorEmail")), actorLike)
                ));
            }
            addEquals(predicates, cb, root.get("actorRole"), filter.role());
            addLike(predicates, cb, root.get("action"), filter.action());
            addEquals(predicates, cb, root.get("entityType"), filter.entityType());
            addEquals(predicates, cb, root.get("status"), filter.status());
            addEquals(predicates, cb, root.get("httpMethod"), filter.httpMethod());
            addEquals(predicates, cb, root.get("browser"), filter.browser());
            addEquals(predicates, cb, root.get("operatingSystem"), filter.operatingSystem());
            if (filter.fromDate() != null) predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), filter.fromDate()));
            if (filter.toDate() != null) predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), filter.toDate()));
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static void addLike(List<Predicate> predicates, jakarta.persistence.criteria.CriteriaBuilder cb, jakarta.persistence.criteria.Path<String> path, String value) {
        if (value != null && !value.isBlank()) predicates.add(cb.like(cb.lower(path), "%" + value.toLowerCase(Locale.ROOT) + "%"));
    }

    private static void addEquals(List<Predicate> predicates, jakarta.persistence.criteria.CriteriaBuilder cb, jakarta.persistence.criteria.Path<String> path, String value) {
        if (value != null && !value.isBlank()) predicates.add(cb.equal(cb.lower(path), value.toLowerCase(Locale.ROOT)));
    }

    private String mostCommonAction(List<AuditLog> logs) {
        return logs.stream().collect(java.util.stream.Collectors.groupingBy(AuditLog::getAction, java.util.stream.Collectors.counting()))
            .entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("UNKNOWN");
    }

    private String timelineKey(LocalDate day) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (day.equals(today)) return "Today";
        if (day.equals(today.minusDays(1))) return "Yesterday";
        if (!day.isBefore(today.minusDays(7))) return "Last 7 Days";
        return "Older";
    }

    private String csv(List<AuditLogResponse> logs) {
        StringBuilder out = new StringBuilder("Timestamp,Actor,Role,Action,Category,Entity,Status,IP,Browser,Execution Time,Request ID\n");
        logs.forEach(log -> out.append(csvCell(log.createdAt())).append(',').append(csvCell(log.actorName())).append(',')
            .append(csvCell(log.actorRole())).append(',').append(csvCell(log.action())).append(',').append(csvCell(log.category())).append(',')
            .append(csvCell(log.entityType())).append(',').append(csvCell(log.status())).append(',').append(csvCell(log.ipAddress())).append(',')
            .append(csvCell(log.browser())).append(',').append(csvCell(log.executionTime())).append(',').append(csvCell(log.requestId())).append('\n'));
        return out.toString();
    }

    private byte[] excel(List<AuditLogResponse> logs) {
        String[] headers = {"Timestamp", "Actor", "Role", "Action", "Category", "Entity", "Status", "IP", "Browser", "Execution Time", "Request ID"};
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Audit logs");
            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            for (int index = 0; index < logs.size(); index++) {
                AuditLogResponse log = logs.get(index);
                Object[] values = {log.createdAt(), log.actorName(), log.actorRole(), log.action(), log.category(), log.entityType(),
                    log.status(), log.ipAddress(), log.browser(), log.executionTime(), log.requestId()};
                Row row = sheet.createRow(index + 1);
                for (int col = 0; col < values.length; col++) row.createCell(col).setCellValue(values[col] == null ? "" : values[col].toString());
            }
            workbook.write(bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not create Excel export", e);
        }
    }

    private byte[] pdf(List<AuditLogResponse> logs) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            PDPageContentStream content = new PDPageContentStream(document, page);
            float y = 750;
            content.beginText();
            content.setFont(PDType1Font.HELVETICA_BOLD, 14);
            content.newLineAtOffset(36, y);
            content.showText("Audit Logs");
            content.endText();
            y -= 28;
            for (AuditLogResponse log : logs) {
                if (y < 40) {
                    content.close();
                    page = new PDPage(PDRectangle.LETTER);
                    document.addPage(page);
                    content = new PDPageContentStream(document, page);
                    y = 750;
                }
                String line = (log.createdAt() + " | " + log.actorName() + " | " + log.action() + " | " + log.status())
                    .replaceAll("[^\\x20-\\x7E]", "?");
                if (line.length() > 105) line = line.substring(0, 102) + "...";
                content.beginText();
                content.setFont(PDType1Font.HELVETICA, 8);
                content.newLineAtOffset(36, y);
                content.showText(line);
                content.endText();
                y -= 12;
            }
            content.close();
            document.save(bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not create PDF export", e);
        }
    }

    private String csvCell(Object value) {
        String text = value == null ? "" : value.toString();
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    private static String displayName(User user) {
        String name = ((user.getFirstName() == null ? "" : user.getFirstName()) + " " + (user.getLastName() == null ? "" : user.getLastName())).trim();
        return name.isBlank() ? user.getEmail() : name;
    }

    private static String clientIp(HttpServletRequest request) {
        // Forwarded headers are caller-controlled unless the immediate proxy is
        // explicitly trusted and overwrites them. Record the TCP peer until that
        // proxy boundary is configured; do not let a client forge audit metadata.
        return request.getRemoteAddr();
    }

    private static String firstPresent(String... values) {
        for (String value : values) if (value != null && !value.isBlank()) return value;
        return null;
    }

    private static String browser(String userAgent) {
        String ua = userAgent == null ? "" : userAgent;
        if (ua.contains("Edg")) return "Edge";
        if (ua.contains("Chrome")) return "Chrome";
        if (ua.contains("Firefox")) return "Firefox";
        if (ua.contains("Safari")) return "Safari";
        return "Unknown";
    }

    private static String operatingSystem(String userAgent) {
        String ua = userAgent == null ? "" : userAgent;
        if (ua.contains("Windows")) return "Windows";
        if (ua.contains("Mac OS")) return "macOS";
        if (ua.contains("Android")) return "Android";
        if (ua.contains("iPhone") || ua.contains("iPad")) return "iOS";
        if (ua.contains("Linux")) return "Linux";
        return "Unknown";
    }

    private static String deviceType(String userAgent) {
        String ua = userAgent == null ? "" : userAgent.toLowerCase(Locale.ROOT);
        if (ua.contains("mobile") || ua.contains("iphone") || ua.contains("android")) return "Mobile";
        if (ua.contains("ipad") || ua.contains("tablet")) return "Tablet";
        return "Desktop";
    }

    public record AuditLogFilter(String search, String actor, String role, String action, String entityType, String status,
                                 Instant fromDate, Instant toDate, String tenant, String httpMethod, String browser,
                                 String operatingSystem) {}
    public record AuditActor(UUID actorId, String actorName, String actorEmail, String actorRole) {}
    public record AuditRequestInfo(String endpoint, String httpMethod, String requestId, String ipAddress, String userAgent,
                                   String browser, String operatingSystem, String deviceType) {}
    public record AuditEvent(String tenantId, UUID actorId, String actorName, String actorEmail, String actorRole,
                             String action, String category, String entityType, String entityId, String entityName,
                             String endpoint, String httpMethod, String requestId, String ipAddress, String userAgent,
                             String browser, String operatingSystem, String deviceType, String oldValue, String newValue,
                             String metadata, String status, String failureReason, Long executionTime) {}
    public record ExportedAuditLogs(String fileName, String contentType, byte[] bytes) {}
}
