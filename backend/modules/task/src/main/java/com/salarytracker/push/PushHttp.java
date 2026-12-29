package com.salarytracker.push;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;

/** 推送用的 HTTP 客户端与出站 URL 安全校验：防 SSRF、禁重定向、限超时。 */
final class PushHttp {
    static final Set<String> FEISHU_ALLOWED_HOSTS = Set.of("open.feishu.cn", "open.larksuite.com");

    private PushHttp() {
    }

    static RestClient client() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(factory).build();
    }

    /**
     * 校验出站推送目标 URL，防止 SSRF 探测本机/内网/云元数据地址。
     *
     * @param raw          用户填写的 URL
     * @param allowedHosts 允许的域名白名单（空集合表示允许任意公网域名）
     * @param requireHttps 是否强制 HTTPS
     */
    static void validateOutboundUrl(String raw, Set<String> allowedHosts, boolean requireHttps) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("推送目标地址不能为空");
        }
        URI uri;
        try {
            uri = URI.create(raw.trim());
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("推送目标地址格式不正确");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (requireHttps) {
            if (!"https".equals(scheme)) {
                throw new IllegalArgumentException("推送目标地址必须使用 https://");
            }
        } else if (!"https".equals(scheme) && !"http".equals(scheme)) {
            throw new IllegalArgumentException("推送目标地址需要以 http(s):// 开头");
        }
        if (uri.getRawUserInfo() != null) {
            throw new IllegalArgumentException("推送目标地址不允许包含认证凭据");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("推送目标地址缺少合法主机名");
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        if ("localhost".equals(normalizedHost) || normalizedHost.endsWith(".localhost")
                || normalizedHost.endsWith(".local") || normalizedHost.endsWith(".internal")) {
            throw new IllegalArgumentException("推送目标地址不允许指向本机或内网主机");
        }
        if (allowedHosts != null && !allowedHosts.isEmpty() && !hostAllowed(normalizedHost, allowedHosts)) {
            throw new IllegalArgumentException("推送目标域名不在允许列表中");
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (Exception exception) {
            throw new IllegalArgumentException("推送目标域名无法解析");
        }
        if (addresses.length == 0) {
            throw new IllegalArgumentException("推送目标域名无法解析");
        }
        for (InetAddress address : addresses) {
            if (isDisallowedAddress(address)) {
                throw new IllegalArgumentException("推送目标地址不允许指向内网或保留 IP");
            }
        }
    }

    private static boolean hostAllowed(String host, Set<String> allowedHosts) {
        for (String allowed : allowedHosts) {
            if (host.equals(allowed) || host.endsWith("." + allowed)) return true;
        }
        return false;
    }

    static boolean isDisallowedAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;
            // 0.0.0.0/8, 100.64.0.0/10 (CGNAT), 169.254.0.0/16 (link-local/metadata), 192.0.0.0/24, 198.18.0.0/15
            if (b0 == 0) return true;
            if (b0 == 100 && b1 >= 64 && b1 <= 127) return true;
            if (b0 == 169 && b1 == 254) return true;
            if (b0 == 192 && b1 == 0 && (bytes[2] & 0xFF) == 0) return true;
            if (b0 == 198 && (b1 == 18 || b1 == 19)) return true;
        } else if (bytes.length == 16) {
            int b0 = bytes[0] & 0xFF;
            // IPv6 ULA fc00::/7
            if ((b0 & 0xFE) == 0xFC) return true;
        }
        return false;
    }

    static String text(String value) {
        return value == null ? "" : value.trim();
    }

    static String truncate(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }
}
