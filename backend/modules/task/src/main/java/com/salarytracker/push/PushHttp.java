package com.salarytracker.push;

import com.salarytracker.platform.SafeOutboundHttp;
import org.springframework.web.client.RestClient;

import java.net.InetAddress;
import java.time.Duration;
import java.util.Set;

/** 推送用的 HTTP 客户端与出站 URL 安全校验：DNS 单次解析 IP Pinning、防 SSRF、禁重定向、限超时。 */
final class PushHttp {
    private PushHttp() {
    }

    static RestClient client() {
        return SafeOutboundHttp.buildRestClient(
                RestClient.builder(), Duration.ofSeconds(5), Duration.ofSeconds(10), false);
    }

    /**
     * 校验出站推送目标 URL，防止 SSRF 探测本机/内网/云元数据地址。
     *
     * @param raw          用户填写的 URL
     * @param allowedHosts 允许的域名白名单（空集合表示允许任意公网域名）
     * @param requireHttps 是否强制 HTTPS
     */
    static void validateOutboundUrl(String raw, Set<String> allowedHosts, boolean requireHttps) {
        try {
            SafeOutboundHttp.validateOutboundUrl(raw, allowedHosts, requireHttps, false);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("推送" + exception.getMessage());
        }
    }

    static boolean isDisallowedAddress(InetAddress address) {
        return SafeOutboundHttp.isDisallowedAddress(address);
    }

    static String text(String value) {
        return value == null ? "" : value.trim();
    }

    static String truncate(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }
}
