package com.saas.platform.audit;

import tools.jackson.databind.ObjectMapper;
import com.saas.platform.audit.AuditLogService.AuditActor;
import com.saas.platform.audit.AuditLogService.AuditEvent;
import com.saas.platform.audit.AuditLogService.AuditRequestInfo;
import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.tenant.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Aspect
@Component
public class AuditLogAspect {
    private static final Logger log = LoggerFactory.getLogger(AuditLogAspect.class);

    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;

    public AuditLogAspect(AuditLogService auditLogService, ObjectMapper objectMapper) {
        this.auditLogService = auditLogService;
        this.objectMapper = objectMapper;
    }

    @Around("@annotation(audited)")
    public Object logAudit(ProceedingJoinPoint joinPoint, Audited audited) throws Throwable {
        long start = System.nanoTime();
        Object result = null;
        Throwable failure = null;
        try {
            result = joinPoint.proceed();
            return result;
        } catch (Throwable ex) {
            failure = ex;
            throw ex;
        } finally {
            try {
                record(joinPoint, audited, result, failure, (System.nanoTime() - start) / 1_000_000);
            } catch (Exception auditFailure) {
                log.warn("Audit logging failed for {}", joinPoint.getSignature().toShortString(), auditFailure);
            }
        }
    }

    private void record(ProceedingJoinPoint joinPoint, Audited audited, Object result, Throwable failure, long elapsedMs) {
        JwtAuthentication principal = principal();
        AuditActor actor = auditLogService.actorFrom(principal);
        AuditRequestInfo request = AuditLogService.requestInfo(currentRequest());
        // Invitation URLs carry the token in the path, so do not store it
        String endpoint = request.endpoint();
        if ("OrganizationInvite".equals(audited.entityType())) {
            endpoint = null;
        }
        auditLogService.record(new AuditEvent(
            TenantContext.getCurrentTenant(),
            actor.actorId(),
            actor.actorName(),
            actor.actorEmail(),
            actor.actorRole(),
            audited.action().isBlank() ? joinPoint.getSignature().getName() : audited.action(),
            audited.category(),
            audited.entityType().isBlank() ? joinPoint.getTarget().getClass().getSimpleName() : audited.entityType(),
            audited.entityId().isBlank() ? resolveEntityId(joinPoint, result) : audited.entityId(),
            audited.entityName().isBlank() ? null : audited.entityName(),
            endpoint,
            request.httpMethod(),
            request.requestId(),
            request.ipAddress(),
            request.userAgent(),
            request.browser(),
            request.operatingSystem(),
            request.deviceType(),
            null, // oldValue
            null, // newValue: response bodies may contain secrets
            null, // metadata: request arguments may contain secrets
            failure == null ? "SUCCESS" : "FAILED",
            failure == null ? null : failure.getClass().getSimpleName(),
            elapsedMs
        ));
    }

    private JwtAuthentication principal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        Object principal = authentication == null ? null : authentication.getPrincipal();
        return principal instanceof JwtAuthentication jwt ? jwt : null;
    }

    private HttpServletRequest currentRequest() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs == null ? null : attrs.getRequest();
    }

    private String resolveEntityId(ProceedingJoinPoint joinPoint, Object result) {
        for (Object arg : joinPoint.getArgs()) {
            if (arg instanceof java.util.UUID) return arg.toString();
        }
        Object body = result instanceof org.springframework.http.ResponseEntity<?> response
                ? response.getBody() : result;
        if (body == null) return null;
        var id = objectMapper.valueToTree(body).get("id");
        return id == null || id.isNull() ? null : id.asString();
    }
}