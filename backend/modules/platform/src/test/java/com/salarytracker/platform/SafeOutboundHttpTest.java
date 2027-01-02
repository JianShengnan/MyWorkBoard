package com.salarytracker.platform;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.salarytracker.platform.ai.LlmGateway;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SafeOutboundHttpTest {

    @Test
    void blocksPrivateReservedUlaIpv4MappedAndNat64Addresses() throws Exception {
        String[] blocked = {
                "127.0.0.1", "10.0.0.1", "172.16.0.1", "172.31.255.254",
                "192.168.1.1", "169.254.169.254", "100.64.0.1", "0.0.0.0",
                "192.0.0.1", "198.18.0.1", "224.0.0.1", "240.0.0.1",
                "::", "::1", "fc00::1", "fd12::1", "fe80::1", "ff02::1",
                "::ffff:127.0.0.1", "::ffff:169.254.169.254", "::ffff:10.0.0.2",
                "64:ff9b::7f00:1", "64:ff9b::a9fe:a9fe"
        };
        for (String ip : blocked) {
            assertTrue(SafeOutboundHttp.isDisallowedAddress(InetAddress.getByName(ip)),
                    "Expected blocked address: " + ip);
        }
        assertFalse(SafeOutboundHttp.isDisallowedAddress(InetAddress.getByName("1.1.1.1")));
        assertFalse(SafeOutboundHttp.isDisallowedAddress(InetAddress.getByName("8.8.8.8")));
        assertFalse(SafeOutboundHttp.isDisallowedAddress(InetAddress.getByName("2606:4700:4700::1111")));
    }

    @Test
    void pinningDnsResolverRejectsLocalAndPrivateHosts() {
        var resolver = SafeOutboundHttp.pinningDnsResolver(false);
        assertThrows(UnknownHostException.class, () -> resolver.resolve("localhost"));
        assertThrows(UnknownHostException.class, () -> resolver.resolve("metadata.internal"));
        assertThrows(UnknownHostException.class, () -> resolver.resolve("127.0.0.1"));
        assertThrows(UnknownHostException.class, () -> resolver.resolve("169.254.169.254"));
    }

    @Test
    void llmGatewayWithPrivateNetworkDisabledBlocksLoopbackAtConnectTime() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat", exchange -> {
            hits.incrementAndGet();
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        server.start();
        try {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/chat";
            LlmGateway gateway = new LlmGateway(new ObjectMapper(), RestClient.builder(),
                    endpoint, "test-model", "test-key", false);

            assertThrows(RuntimeException.class, () -> gateway.chat("hello"));
            assertThrows(RuntimeException.class, () -> gateway.agentTurnStreaming(
                    new LlmGateway.RuntimeConfig(endpoint, "test-model", "test-key", 0.1, 5_000, "DEEPSEEK"),
                    List.of(LlmGateway.AgentMessage.user("hello")),
                    List.of(),
                    ignored -> { }));
            assertEquals(0, hits.get(), "Loopback request must be blocked before reaching local server");
        } finally {
            server.stop(0);
        }
    }
}
