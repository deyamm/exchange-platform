package com.exchange.platform.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.http.ResponseEntity;

/** 运行正式Gateway配置并验证research前缀转发；下游仅为隔离HTTP探针。 */
@SpringBootTest(classes = GatewayServerApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayResearchRouteIntegrationTest {
    private static final AtomicReference<String> REQUEST = new AtomicReference<>();
    private static HttpServer downstream;

    @LocalServerPort
    private int gatewayPort;

    @Autowired
    private TestRestTemplate http;

    @BeforeAll
    static void startIsolatedResearchProbe() throws Exception {
        try (ServerSocket socket = new ServerSocket()) {
            socket.setReuseAddress(false);
            socket.bind(new InetSocketAddress("127.0.0.1", 8083));
        }
        downstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 8083), 0);
        downstream.createContext("/", exchange -> {
            REQUEST.set(exchange.getRequestURI().toString());
            byte[] body = "research-route-probe".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        downstream.start();
    }

    @AfterAll
    static void stopIsolatedResearchProbe() {
        if (downstream != null) downstream.stop(0);
    }

    @Test
    void forwardsResearchApiPathAndQueryToConfiguredUpstream() {
        ResponseEntity<String> response = http.getForEntity(
            "http://127.0.0.1:" + gatewayPort + "/api/v1/research/portfolios?assetType=STOCK&pageNo=2",
            String.class);
        assertThat(response.getStatusCodeValue()).isEqualTo(200);
        assertThat(response.getBody()).isEqualTo("research-route-probe");
        assertThat(REQUEST.get()).isEqualTo("/api/v1/research/portfolios?assetType=STOCK&pageNo=2");
    }
}
