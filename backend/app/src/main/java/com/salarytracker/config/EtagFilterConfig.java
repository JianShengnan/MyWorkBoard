package com.salarytracker.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.DigestUtils;
import org.springframework.util.StreamUtils;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * 为低频只读配置/字典端点启用弱 ETag（If-None-Match -> 304 Not Modified）。
 * 严格限定 URL 列表，避免对 SSE 流式响应或大文件下载进行响应体缓冲。
 *
 * <p>计算摘要时剥离 {@code ApiResponse} 每次请求生成的随机 {@code traceId}，
 * 避免业务数据未变化时 ETag 随之抖动、304 无法命中的问题；原始响应体中的 {@code traceId} 保持不变。</p>
 */
@Configuration
public class EtagFilterConfig {
    private static final Pattern TRACE_ID_FIELD = Pattern.compile(",\\s*\"traceId\"\\s*:\\s*\"[^\"]*\"");

    @Bean
    public FilterRegistrationBean<ShallowEtagHeaderFilter> readOnlyEtagFilter() {
        ShallowEtagHeaderFilter filter = createFilter();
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

    static ShallowEtagHeaderFilter createFilter() {
        ShallowEtagHeaderFilter filter = new ShallowEtagHeaderFilter() {
            @Override
            protected String generateETagHeaderValue(InputStream inputStream, boolean isWeak) throws IOException {
                byte[] bytes = StreamUtils.copyToByteArray(inputStream);
                String body = new String(bytes, StandardCharsets.UTF_8);
                byte[] stable = TRACE_ID_FIELD.matcher(body).replaceAll("").getBytes(StandardCharsets.UTF_8);
                StringBuilder builder = new StringBuilder(37);
                if (isWeak) builder.append("W/");
                builder.append("\"0");
                DigestUtils.appendMd5DigestAsHex(stable, builder);
                builder.append('"');
                return builder.toString();
            }
        };
        filter.setWriteWeakETag(true);
        return filter;
    }
}
