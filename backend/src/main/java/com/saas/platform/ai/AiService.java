package com.saas.platform.ai;

import org.springframework.stereotype.Service;

@Service
public class AiService {

    public String summarize(String text) {
        // In production: call OpenAI/Claude API
        return "Summary: " + text.substring(0, Math.min(100, text.length())) + "...";
    }

    public String generateImage(String prompt) {
        // In production: call DALL-E/Midjourney API
        return "https://cdn.example.com/generated/" + prompt.hashCode() + ".png";
    }
}
