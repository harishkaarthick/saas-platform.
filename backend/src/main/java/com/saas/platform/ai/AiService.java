package com.saas.platform.ai;

import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AiService {

    public String summarize(String text) {
        throw providerUnavailable();
    }

    public String generateImage(String prompt) {
        throw providerUnavailable();
    }

    private static ResponseStatusException providerUnavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "AI provider integration is not configured");
    }
}
