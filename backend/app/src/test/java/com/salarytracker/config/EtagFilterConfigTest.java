package com.salarytracker.config;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class EtagFilterConfigTest {
    @Test
    void returns304WhenOnlyApiResponseTraceIdChanges() throws Exception {
        ShallowEtagHeaderFilter filter = EtagFilterConfig.createFilter();

        MockHttpServletRequest firstReq = new MockHttpServletRequest("GET", "/api/v1/tasks/lists");
        MockHttpServletResponse firstRes = new MockHttpServletResponse();
        FilterChain firstChain = (req, res) -> {
            res.setContentType("application/json");
            res.getOutputStream().write("{\"data\":[{\"id\":\"a\"}],\"traceId\":\"trace-1\"}".getBytes(StandardCharsets.UTF_8));
        };
        filter.doFilter(firstReq, firstRes, firstChain);

        String etag = firstRes.getHeader("ETag");
        assertNotNull(etag);
        assertEquals(200, firstRes.getStatus());

        MockHttpServletRequest secondReq = new MockHttpServletRequest("GET", "/api/v1/tasks/lists");
        secondReq.addHeader("If-None-Match", etag);
        MockHttpServletResponse secondRes = new MockHttpServletResponse();
        FilterChain secondChain = (req, res) -> {
            res.setContentType("application/json");
            res.getOutputStream().write("{\"data\":[{\"id\":\"a\"}],\"traceId\":\"trace-2\"}".getBytes(StandardCharsets.UTF_8));
        };
        filter.doFilter(secondReq, secondRes, secondChain);

        assertEquals(304, secondRes.getStatus());
        assertEquals(0, secondRes.getContentAsByteArray().length);
    }
}
