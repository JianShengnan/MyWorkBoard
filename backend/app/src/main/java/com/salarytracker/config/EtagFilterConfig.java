package com.salarytracker.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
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
 * <p>显式运行于 Security 过滤器链内（LOWEST_PRECEDENCE - 10），避免对 401/403 未授权响应浪费摘要计算；
 * 仅当响应体实际包含 {@code "traceId"} 时才解码剥离随机 {@code traceId}，减少无谓字符串拷贝。</p>
 */
@Configuration
public class EtagFilterConfig {
    private static final Pattern TRACE_ID_FIELD = Pattern.compile(",\\s*\"traceId\"\\s*:\\s*\"[^\"]*\"");
    private static final byte[] TRACE_ID_MARKER = "\"traceId\"".getBytes(StandardCharsets.UTF_8);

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
        registration.setOrder(Ordered.LOWEST_PRECEDENCE - 10);
        return registration;
    }

    static ShallowEtagHeaderFilter createFilter() {
        ShallowEtagHeaderFilter filter = new ShallowEtagHeaderFilter() {
            @Override
            protected String generateETagHeaderValue(InputStream inputStream, boolean isWeak) throws IOException {
                byte[] bytes = StreamUtils.copyToByteArray(inputStream);
                byte[] stable = containsBytes(bytes, TRACE_ID_MARKER)
                        ? TRACE_ID_FIELD.matcher(new String(bytes, StandardCharsets.UTF_8)).replaceAll("")
                                .getBytes(StandardCharsets.UTF_8)
                        : bytes;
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

    private static boolean containsBytes(byte[] haystack, byte[] needle) {
        if (needle.length == 0 || haystack.length < needle.length) return false;
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) continue outer;
            }
            return true;
        }
        return false;
    }
}
