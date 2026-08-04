package com.saas.platform.apikey;

import com.saas.platform.apikey.ApiKeyService.ApiKeyGenerationResult;
import com.saas.platform.apikey.ApiKeyService.ApiKeyListItem;
import com.saas.platform.auth.JwtTokenProvider;
import com.saas.platform.tenant.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/api-keys")
@PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
public class ApiKeyManagementController {

    private final ApiKeyService apiKeyService;

    public ApiKeyManagementController(ApiKeyService apiKeyService) {
        this.apiKeyService = apiKeyService;
    }

    @PostMapping
    public ResponseEntity<ApiKeyGenerationResult> createKey(
            @Valid @RequestBody CreateApiKeyRequest request,
            @AuthenticationPrincipal JwtTokenProvider.JwtAuthentication principal) {

        String tenantId = TenantContext.getCurrentTenant();
        ApiKeyGenerationResult result = apiKeyService.generateKey(
            tenantId,
            request.name(),
            principal.userId(),
            request.scopes(),
            request.expiryDays()
        );

        return ResponseEntity.ok(result);
    }

    @GetMapping
    public ResponseEntity<List<ApiKeyListItem>> listKeys() {
        String tenantId = TenantContext.getCurrentTenant();
        return ResponseEntity.ok(apiKeyService.listKeys(tenantId));
    }

    @DeleteMapping("/{keyId}")
    public ResponseEntity<Void> revokeKey(@PathVariable UUID keyId) {
        String tenantId = TenantContext.getCurrentTenant();
        apiKeyService.revokeKey(keyId, tenantId);
        return ResponseEntity.noContent().build();
    }

    public record CreateApiKeyRequest(
        @NotBlank @Size(max = 255) String name,
        List<String> scopes,
        Integer expiryDays
    ) {}
}
