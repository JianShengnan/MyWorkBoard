package com.salarytracker.platform;

import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.Timeout;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;

/**
 * 安全的出站 HTTP 客户端工厂（基于 Apache HttpClient 5）：
 * - 在连接建立阶段通过自定义 {@link DnsResolver} 单次解析并校验全部 IP，
 *   防止预校验与实际连接之间的 DNS Rebinding TOCTOU；
 * - 校验通过后由 HttpClient 直接连接已钉住的 IP，同时保留原始 Host 与 TLS SNI/证书校验；
 * - 默认禁用 HTTP 重定向，防止 302 跳转至内网/元数据地址。
 */
public final class SafeOutboundHttp {
    private SafeOutboundHttp() {
    }

    /** 构造带 DNS 解析校验与 IP Pinning 的 HttpClient 5 客户端。 */
    public static CloseableHttpClient buildHttpClient(Duration connectTimeout,
                                                      Duration responseTimeout,
                                                      boolean allowPrivateNetwork) {
        Timeout connect = Timeout.of(connectTimeout);
        Timeout response = Timeout.of(responseTimeout);
        PoolingHttpClientConnectionManager connectionManager = PoolingHttpClientConnectionManagerBuilder.create()
                .setDnsResolver(pinningDnsResolver(allowPrivateNetwork))
                .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(connect)
                        .setSocketTimeout(response)
                        .build())
                .build();
        RequestConfig requestConfig = RequestConfig.custom()
                .setResponseTimeout(response)
                .setRedirectsEnabled(false)
                .build();
        return HttpClients.custom()
                .setConnectionManager(connectionManager)
                .setDefaultRequestConfig(requestConfig)
                .disableRedirectHandling()
                .build();
    }

    /** 构造基于 {@link #buildHttpClient} 的 Spring RestClient。 */
    public static RestClient buildRestClient(RestClient.Builder builder,
                                             Duration connectTimeout,
                                             Duration readTimeout,
                                             boolean allowPrivateNetwork) {
        CloseableHttpClient httpClient = buildHttpClient(connectTimeout, readTimeout, allowPrivateNetwork);
        HttpComponentsClientHttpRequestFactory factory = new HttpComponentsClientHttpRequestFactory(httpClient);
        factory.setConnectTimeout(connectTimeout);
        return builder.requestFactory(factory).build();
    }

    /**
     * 自定义 DNS 解析器：单次解析并校验所有返回的 IP；若任一 IP 属于私网/保留段则直接拒绝连接。
     */
    public static DnsResolver pinningDnsResolver(boolean allowPrivateNetwork) {
        if (allowPrivateNetwork) {
            return SystemDefaultDnsResolver.INSTANCE;
        }
        return new DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) throws UnknownHostException {
                if (isDisallowedHostname(host)) {
                    throw new UnknownHostException("目标地址不允许指向本机或内网主机: " + host);
                }
                InetAddress[] addresses = SystemDefaultDnsResolver.INSTANCE.resolve(host);
                if (addresses == null || addresses.length == 0) {
                    throw new UnknownHostException("目标域名无法解析: " + host);
                }
                for (InetAddress address : addresses) {
                    if (isDisallowedAddress(address)) {
                        throw new UnknownHostException("目标地址不允许指向内网或保留 IP: " + host);
                    }
                }
                return addresses;
            }

            @Override
            public String resolveCanonicalHostname(String host) throws UnknownHostException {
                return SystemDefaultDnsResolver.INSTANCE.resolveCanonicalHostname(host);
            }
        };
    }

    /** 同步校验出站 URL 格式、协议、主机白名单与当前解析 IP。 */
    public static void validateOutboundUrl(String raw,
                                           Set<String> allowedHosts,
                                           boolean requireHttps,
                                           boolean allowPrivateNetwork) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("目标地址不能为空");
        }
        URI uri;
        try {
            uri = URI.create(raw.trim());
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("目标地址格式不正确");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (requireHttps) {
            if (!"https".equals(scheme)) {
                throw new IllegalArgumentException("目标地址必须使用 https://");
            }
        } else if (!"https".equals(scheme) && !"http".equals(scheme)) {
            throw new IllegalArgumentException("目标地址需要以 http(s):// 开头");
        }
        if (uri.getRawUserInfo() != null) {
            throw new IllegalArgumentException("目标地址不允许包含认证凭据");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("目标地址缺少合法主机名");
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        if (!allowPrivateNetwork && isDisallowedHostname(normalizedHost)) {
            throw new IllegalArgumentException("目标地址不允许指向本机或内网主机");
        }
        if (allowedHosts != null && !allowedHosts.isEmpty() && !hostAllowed(normalizedHost, allowedHosts)) {
            throw new IllegalArgumentException("目标域名不在允许列表中");
        }
        if (!allowPrivateNetwork) {
            InetAddress[] addresses;
            try {
                addresses = InetAddress.getAllByName(host);
            } catch (Exception exception) {
                throw new IllegalArgumentException("目标域名无法解析");
            }
            if (addresses.length == 0) {
                throw new IllegalArgumentException("目标域名无法解析");
            }
            for (InetAddress address : addresses) {
                if (isDisallowedAddress(address)) {
                    throw new IllegalArgumentException("目标地址不允许指向内网或保留 IP");
                }
            }
        }
    }

    public static boolean isDisallowedHostname(String host) {
        if (host == null || host.isBlank()) return true;
        String normalized = host.toLowerCase(Locale.ROOT);
        if (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return "localhost".equals(normalized)
                || normalized.endsWith(".localhost")
                || normalized.endsWith(".local")
                || normalized.endsWith(".internal");
    }

    public static boolean isDisallowedAddress(InetAddress address) {
        if (address == null) return true;
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            return isDisallowedIpv4(bytes[0] & 0xFF, bytes[1] & 0xFF, bytes[2] & 0xFF, bytes[3] & 0xFF);
        }
        if (bytes.length == 16) {
            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;
            // IPv6 ULA fc00::/7
            if ((b0 & 0xFE) == 0xFC) return true;
            // IPv6 link-local fe80::/10
            if (b0 == 0xFE && (b1 & 0xC0) == 0x80) return true;
            // IPv6 multicast ff00::/8
            if (b0 == 0xFF) return true;
            // IPv4-mapped IPv6 ::ffff:0:0/96
            if (isIpv4MappedPrefix(bytes)) {
                return isDisallowedIpv4(bytes[12] & 0xFF, bytes[13] & 0xFF, bytes[14] & 0xFF, bytes[15] & 0xFF);
            }
            // NAT64 well-known prefix 64:ff9b::/96
            if (isNat64Prefix(bytes)) {
                return isDisallowedIpv4(bytes[12] & 0xFF, bytes[13] & 0xFF, bytes[14] & 0xFF, bytes[15] & 0xFF);
            }
        }
        return false;
    }

    private static boolean isDisallowedIpv4(int b0, int b1, int b2, int b3) {
        // 0.0.0.0/8, 10.0.0.0/8, 100.64.0.0/10 (CGNAT), 127.0.0.0/8, 169.254.0.0/16 (link-local/metadata),
        // 172.16.0.0/12, 192.0.0.0/24, 192.168.0.0/16, 198.18.0.0/15, 224.0.0.0/4, 240.0.0.0/4 (reserved/broadcast)
        if (b0 == 0 || b0 == 10 || b0 == 127) return true;
        if (b0 == 100 && b1 >= 64 && b1 <= 127) return true;
        if (b0 == 169 && b1 == 254) return true;
        if (b0 == 172 && b1 >= 16 && b1 <= 31) return true;
        if (b0 == 192 && b1 == 0 && b2 == 0) return true;
        if (b0 == 192 && b1 == 168) return true;
        if (b0 == 198 && (b1 == 18 || b1 == 19)) return true;
        if (b0 >= 224) return true;
        return false;
    }

    private static boolean isIpv4MappedPrefix(byte[] bytes) {
        for (int i = 0; i < 10; i++) {
            if (bytes[i] != 0) return false;
        }
        return (bytes[10] & 0xFF) == 0xFF && (bytes[11] & 0xFF) == 0xFF;
    }

    private static boolean isNat64Prefix(byte[] bytes) {
        if ((bytes[0] & 0xFF) != 0x00 || (bytes[1] & 0xFF) != 0x64
                || (bytes[2] & 0xFF) != 0xFF || (bytes[3] & 0xFF) != 0x9B) {
            return false;
        }
        for (int i = 4; i < 12; i++) {
            if (bytes[i] != 0) return false;
        }
        return true;
    }

    private static boolean hostAllowed(String host, Set<String> allowedHosts) {
        for (String allowed : allowedHosts) {
            if (host.equals(allowed) || host.endsWith("." + allowed)) return true;
        }
        return false;
    }
}
