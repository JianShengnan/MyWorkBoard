package com.salarytracker.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.salarytracker.integration.MySqlIntegrationTestSupport;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReportServiceIntegrationTest extends MySqlIntegrationTestSupport {

    @Test
    void reportExcludesNotesFromTaskCounts() {
        long userId = createUser();
        long listId = createList(userId, "工作");
        Timestamp now = Timestamp.from(Instant.now());

        // 2 条真实任务：1 条在办、1 条已完成
        insertTask(userId, listId, "在办任务", "OPEN", "TASK", null);
        insertTask(userId, listId, "完成任务", "COMPLETED", "TASK", now);

        // 3 条笔记：状态同为 OPEN，但不应计入报表的在办/新建任务数
        for (int i = 0; i < 3; i++) {
            insertTask(userId, listId, "笔记-" + i, "OPEN", "NOTE", null);
        }

        ReportService reports = new ReportService(jdbc, new ObjectMapper().findAndRegisterModules());
        ReportService.Report report = reports.build(userId, "WEEK", LocalDate.now(ZoneId.of("Asia/Shanghai")));
        assertEquals(1, report.kpi().open(), "笔记不应计入在办任务数");
        assertEquals(2, report.kpi().created(), "笔记不应计入新建任务数");
        assertEquals(1, report.kpi().completed(), "已完成任务数应为 1");
    }

    private long createUser() {
        String username = "report-note-" + UUID.randomUUID();
        jdbc.update("INSERT INTO app_user(username,password_hash,nickname) VALUES(?, '!', '报表测试')", username);
        return jdbc.queryForObject("SELECT id FROM app_user WHERE username=?", Long.class, username);
    }

    private long createList(long userId, String name) {
        String publicId = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO task_list(public_id,user_id,name,sort_order,archived,deleted,revision) VALUES(?,?,?,1,FALSE,FALSE,1)",
                publicId, userId, name);
        return jdbc.queryForObject("SELECT id FROM task_list WHERE public_id=?", Long.class, publicId);
    }

    private void insertTask(long userId, long listId, String title, String status, String itemKind, Timestamp completedAt) {
        String id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO task(public_id,user_id,list_id,title,description,status,priority,all_day,sort_order,source,completed_at,created_by,client_op_key,item_kind,deleted,revision) " +
                        "VALUES(?,?,?,?,'',?,'NONE',FALSE,1,'WEB',?,?,?,?,FALSE,1)",
                id, userId, listId, title, status, completedAt, userId, "op-" + id, itemKind);
    }
}
