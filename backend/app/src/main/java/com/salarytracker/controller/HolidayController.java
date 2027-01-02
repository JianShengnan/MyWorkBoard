package com.salarytracker.controller;

import com.salarytracker.service.HolidayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 法定节假日接口
 */
@RestController
@Tag(name = "Holidays")
public class HolidayController {

    private final HolidayService holidayService;

    public HolidayController(HolidayService holidayService) {
        this.holidayService = holidayService;
    }

    /** GET /api/v1/holidays?year=2026 -> typed holiday response. */
    @GetMapping("/api/v1/holidays")
    @Operation(operationId = "getHolidays")
    public HolidayService.HolidayResponse holidays(@RequestParam(value = "year", required = false) String year) {
        int y = HolidayService.parseYear(year == null ? "" : year);
        if (y < 0) {
            throw new IllegalArgumentException("year 参数非法，应为 2000-2100 之间的整数");
        }
        return holidayService.getHolidays(y);
    }

    /** POST /api/v1/holidays/{year}/refresh -> 仅管理员可强制刷新节假日缓存与数据表。 */
    @PostMapping("/api/v1/holidays/{year}/refresh")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(operationId = "refreshHolidays")
    public HolidayService.HolidayResponse refresh(@PathVariable("year") String year) {
        int y = HolidayService.parseYear(year == null ? "" : year);
        if (y < 0) {
            throw new IllegalArgumentException("year 参数非法，应为 2000-2100 之间的整数");
        }
        return holidayService.refreshHolidays(y);
    }
}
