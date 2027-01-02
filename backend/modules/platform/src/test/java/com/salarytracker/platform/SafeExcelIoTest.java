package com.salarytracker.platform;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SafeExcelIoTest {

    @Test
    void roundTripsXlsxWithMultipleSheetsAndSparseCells() {
        byte[] xlsx = SafeExcelIo.writeXlsxSheets(List.of(
                new SafeExcelIo.SheetData("收入", List.of("标题", "金额", "备注"),
                        List.of(List.of("工资", "10000", ""), List.of("奖金", "500", "季度"))),
                new SafeExcelIo.SheetData("支出", List.of("标题", "金额"),
                        List.of(List.of("午饭", "35")))
        ));
        List<SafeExcelIo.SheetRow> rows = new ArrayList<>();
        SafeExcelIo.readSheets(xlsx, 20, 100, rows::add);

        assertEquals(5, rows.size());
        assertEquals("收入", rows.get(0).sheetName());
        assertEquals(1, rows.get(0).rowNumber());
        assertEquals("标题", rows.get(0).cells().get(0));
        assertEquals("奖金", rows.get(2).cells().get(0));
        assertEquals("季度", rows.get(2).cells().get(2));
        assertEquals("支出", rows.get(3).sheetName());
        assertEquals("午饭", rows.get(4).cells().get(0));
    }

    @Test
    void readsLegacyOle2XlsFile() throws Exception {
        byte[] xls;
        try (HSSFWorkbook workbook = new HSSFWorkbook();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("账单");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("日期");
            header.createCell(1).setCellValue("金额");
            Row row = sheet.createRow(1);
            row.createCell(0).setCellValue("2026-11-01");
            row.createCell(1).setCellValue("42.50");
            workbook.write(output);
            xls = output.toByteArray();
        }
        List<SafeExcelIo.SheetRow> rows = new ArrayList<>();
        SafeExcelIo.readSheets(xls, 20, 100, rows::add);
        assertEquals(2, rows.size());
        assertEquals("2026-11-01", rows.get(1).cells().get(0));
        assertEquals("42.50", rows.get(1).cells().get(1));
    }

    @Test
    void rejectsSpoofedMagicBytes() {
        byte[] fakeCsv = "标题,金额\n午饭,35\n".getBytes(StandardCharsets.UTF_8);
        byte[] fakeHtml = "<html><body>not excel</body></html>".getBytes(StandardCharsets.UTF_8);
        assertThrows(IllegalArgumentException.class, () -> SafeExcelIo.detectAndValidateFormat(fakeCsv));
        assertThrows(IllegalArgumentException.class, () -> SafeExcelIo.detectAndValidateFormat(fakeHtml));
        assertThrows(IllegalArgumentException.class, () -> SafeExcelIo.detectAndValidateFormat(new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> SafeExcelIo.detectAndValidateFormat(null));
    }

    @Test
    void abortsStreamingWhenRowLimitIsExceeded() {
        List<List<String>> data = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            data.add(List.of("item-" + i));
        }
        byte[] xlsx = SafeExcelIo.writeXlsx("数据", List.of("名称"), data);
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> SafeExcelIo.readSheets(xlsx, 20, 5, row -> { }));
        assertTrue(error.getMessage().contains("5"));
    }
}
