package com.saas.platform.apikey;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
public class ApiKeyService {

    private static final String KEY_PREFIX = "sk_live_";
    private static final int KEY_LENGTH = 48;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);
    private final SecureRandom secureRandom = new SecureRandom();

    private final ApiKeyRepository repository;

    public ApiKeyService(ApiKeyRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public ApiKeyGenerationResult generateKey(String tenantId, String name, UUID createdBy, List<String> scopes, Integer expiryDays) {
        if (repository.existsByTenantIdAndName(tenantId, name)) {
            throw new IllegalArgumentException("API key with name '" + name + "' already exists");
        }

        byte[] randomBytes = new byte[KEY_LENGTH];
        secureRandom.nextBytes(randomBytes);
        String rawKey = KEY_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);

        String keyHash = encoder.encode(rawKey);
        String keyPrefix = rawKey.substring(KEY_PREFIX.length(), KEY_PREFIX.length() + 8);

        ApiKey apiKey = new ApiKey();
        apiKey.setTenant(new com.saas.platform.tenant.Tenant(tenantId, null, null));
        apiKey.setName(name);
        apiKey.setKeyHash(keyHash);
        apiKey.setKeyPrefix(keyPrefix);
        apiKey.setScopes(scopes != null ? scopes : List.of("tickets:write"));
        apiKey.setCreatedBy(new com.saas.platform.user.User() {{ setId(createdBy); }});
        if (expiryDays != null) {
            apiKey.setExpiresAt(Instant.now().plus(expiryDays, ChronoUnit.DAYS));
        }

        repository.save(apiKey);
        return new ApiKeyGenerationResult(apiKey.getId(), rawKey, apiKey.getName(), apiKey.getScopes(), apiKey.getExpiresAt());
    }

    @Transactional(readOnly = true)
    public ApiKeyValidationResult validateKey(String rawKey) {
        if (rawKey == null || !rawKey.startsWith(KEY_PREFIX)) {
            return ApiKeyValidationResult.invalid();
        }

        List<ApiKey> activeKeys = repository.findActiveKeys(Instant.now());

        for (ApiKey key : activeKeys) {
            if (encoder.matches(rawKey, key.getKeyHash())) {
                if (!key.isActive()) {
                    return ApiKeyValidationResult.invalid();
                }
                key.setLastUsedAt(Instant.now());
                repository.save(key);
                return new ApiKeyValidationResult(true, key.getTenant().getId(), key.getScopes(), key.getId());
            }
        }

        return ApiKeyValidationResult.invalid();
    }

    @Transactional
    public void revokeKey(UUID keyId, String tenantId) {
        ApiKey key = repository.findByIdAndTenantId(keyId, tenantId)
            .orElseThrow(() -> new IllegalArgumentException("API key not found"));
        key.setRevoked(true);
        key.setRevokedAt(Instant.now());
        repository.save(key);
    }

    public List<ApiKeyListItem> listKeys(String tenantId) {
        return repository.findByTenantIdAndRevokedFalse(tenantId).stream()
            .map(k -> new ApiKeyListItem(
                k.getId(),
                k.getName(),
                k.getKeyPrefix(),
                k.getScopes(),
                k.getCreatedAt(),
                k.getLastUsedAt(),
                k.getExpiresAt()
            ))
            .toList();
    }

    public record ApiKeyGenerationResult(UUID id, String rawKey, String name, List<String> scopes, Instant expiresAt) {}
    public record ApiKeyValidationResult(boolean valid, String tenantId, List<String> scopes, UUID keyId) {
        public static ApiKeyValidationResult invalid() {
            return new ApiKeyValidationResult(false, null, List.of(), null);
        }
    }
    public record ApiKeyListItem(UUID id, String name, String keyPrefix, List<String> scopes, Instant createdAt, Instant lastUsedAt, Instant expiresAt) {}
}
