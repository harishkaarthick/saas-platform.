package com.saas.platform.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

public final class TestUtils {
    private TestUtils() {
    }

    public static String json(ObjectMapper objectMapper, Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    public static MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder request, String token) {
        return request.header("Authorization", "Bearer " + token);
    }

    public static MockHttpServletRequestBuilder jsonRequest(MockHttpServletRequestBuilder request) {
        return request.contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON);
    }
}
