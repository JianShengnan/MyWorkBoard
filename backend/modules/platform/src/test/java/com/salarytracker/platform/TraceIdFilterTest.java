package com.salarytracker.platform;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraceIdFilterTest {
    private final TraceIdFilter filter = new TraceIdFilter();

    @Test
    void acceptsSafeInboundTraceIdAndCleansUpMdcAndThreadLocal() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/health");
        request.addHeader("X-Trace-Id", "req-abc_123.ok");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> observedMdc = new AtomicReference<>();

        FilterChain chain = (req, res) -> observedMdc.set(MDC.get("traceId"));
        filter.doFilter(request, response, chain);

        assertEquals("req-abc_123.ok", observedMdc.get());
        assertEquals("req-abc_123.ok", response.getHeader("X-Trace-Id"));
        assertNull(MDC.get("traceId"));
    }

    @Test
    void replacesUnsafeOrOversizedInboundTraceIdWithGeneratedUuid() throws Exception {
        String bad = "bad\r\nInjected-Header: 1";
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/health");
        request.addHeader("X-Trace-Id", bad);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> { });

        String assigned = response.getHeader("X-Trace-Id");
        assertNotNull(assigned);
        assertNotEquals(bad, assigned);
        assertTrue(assigned.matches("^[A-Za-z0-9._-]{1,64}$"));
        assertNull(MDC.get("traceId"));
    }
}
