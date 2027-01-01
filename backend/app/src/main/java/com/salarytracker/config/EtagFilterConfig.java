package com.salarytracker.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

/**
 * 为低频只读配置/字典端点启用弱 ETag（If-None-Match -> 304 Not Modified）。
 * 严格限定 URL 列表，避免对 SSE 流式响应或大文件下载进行响应体缓冲。
 */
@Configuration
public class EtagFilterConfig {
    @Bean
    public FilterRegistrationBean<ShallowEtagHeaderFilter> readOnlyEtagFilter() {
        ShallowEtagHeaderFilter filter = new ShallowEtagHeaderFilter();
        filter.setWriteWeakETag(true);
        FilterRegistrationBean<ShallowEtagHeaderFilter> registration = new FilterRegistrationBean<>(filter);
        registration.addUrlPatterns(
                "/api/v1/holidays",
                "/api/v1/worktime/settings",
                "/api/v1/tasks/lists",
                "/api/v1/tasks/tags",
                "/api/v1/tasks/list-groups"
        );
        registration.setName("readOnlyEtagFilter");
        return registration;
    }
}
