package com.salarytracker.task;

import com.salarytracker.identity.CurrentUserResolver;
import com.salarytracker.platform.NotFoundException;
import com.salarytracker.platform.TooManyRequestsException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TaskFeedEtagTest {
    @Test
    void ignoresVolatileDtstampWhenComputingWeakEtag() {
        TaskFeedService service = new TaskFeedService(mock(JdbcTemplate.class), mock(CurrentUserResolver.class));
        String first = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:abc\r\nDTSTAMP:20270101T100000Z\r\nSUMMARY:日报\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n";
        String second = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:abc\r\nDTSTAMP:20270101T101500Z\r\nSUMMARY:日报\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n";
        String changed = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:abc\r\nDTSTAMP:20270101T101500Z\r\nSUMMARY:周报\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n";

        String tag1 = service.computeEtag(first);
        String tag2 = service.computeEtag(second);
        String tag3 = service.computeEtag(changed);

        assertTrue(tag1.startsWith("W/\""));
        assertEquals(tag1, tag2);
        assertNotEquals(tag1, tag3);
    }

    @Test
    void rateLimitsRandomTokensByIpWith429() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());
        TaskFeedService service = new TaskFeedService(jdbc, mock(CurrentUserResolver.class));

        for (int i = 0; i < 120; i++) {
            String suffix = String.format("%04d", i);
            String token = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLM" + suffix;
            assertThrows(NotFoundException.class, () -> service.feed(token, "203.0.113.10"));
        }
        String overflowToken = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLM9999";
        assertThrows(TooManyRequestsException.class, () -> service.feed(overflowToken, "203.0.113.10"));
    }
}
