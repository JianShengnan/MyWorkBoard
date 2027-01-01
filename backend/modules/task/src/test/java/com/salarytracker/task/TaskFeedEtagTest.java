package com.salarytracker.task;

import com.salarytracker.identity.CurrentUserResolver;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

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
}
