package com.salarytracker.push;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PushHttpSecurityTest {
    @Test
    void blocksLoopbackPrivateLinkLocalAndMetadataAddresses() throws Exception {
        assertTrue(PushHttp.isDisallowedAddress(InetAddress.getByName("127.0.0.1")));
        assertTrue(PushHttp.isDisallowedAddress(InetAddress.getByName("10.0.0.1")));
        assertTrue(PushHttp.isDisallowedAddress(InetAddress.getByName("172.16.0.1")));
        assertTrue(PushHttp.isDisallowedAddress(InetAddress.getByName("192.168.1.1")));
        assertTrue(PushHttp.isDisallowedAddress(InetAddress.getByName("169.254.169.254")));
        assertTrue(PushHttp.isDisallowedAddress(InetAddress.getByName("100.64.0.1")));
        assertTrue(PushHttp.isDisallowedAddress(InetAddress.getByName("0.0.0.0")));
        assertTrue(PushHttp.isDisallowedAddress(InetAddress.getByName("::1")));
        assertTrue(PushHttp.isDisallowedAddress(InetAddress.getByName("fc00::1")));
        assertFalse(PushHttp.isDisallowedAddress(InetAddress.getByName("8.8.8.8")));
    }

    @Test
    void rejectsLocalhostHttpAndNonAllowedFeishuHosts() {
        assertThrows(IllegalArgumentException.class,
                () -> PushHttp.validateOutboundUrl("http://127.0.0.1:8080/internal", Set.of(), true));
        assertThrows(IllegalArgumentException.class,
                () -> PushHttp.validateOutboundUrl("https://localhost/hook", Set.of(), true));
        assertThrows(IllegalArgumentException.class,
                () -> PushHttp.validateOutboundUrl("https://evil.example.com/hook", PushHttp.FEISHU_ALLOWED_HOSTS, true));
        assertThrows(IllegalArgumentException.class,
                () -> PushHttp.validateOutboundUrl("https://user:pass@open.feishu.cn/open-apis/bot/v2/hook/abc",
                        PushHttp.FEISHU_ALLOWED_HOSTS, true));
    }
}
