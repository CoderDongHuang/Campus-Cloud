package com.sharecampus.search.controller;

import com.sharecampus.common.security.UserContext;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SearchStreamControllerTest {
    @Test void relaysUtf8FramesAndTrustedTenantToPythonProtocol() throws Exception {
        var tenant = new AtomicReference<String>();
        var key = new AtomicReference<String>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/search/stream", exchange -> {
            tenant.set(exchange.getRequestHeaders().getFirst("X-Tenant-Id"));
            key.set(exchange.getRequestHeaders().getFirst("X-Stream-Key"));
            byte[] body = "event: product\ndata: {\"name\":\"电脑维修\"}\n\nevent: done\ndata: {}\n\n".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream;charset=UTF-8");
            exchange.sendResponseHeaders(200, 0);
            for (byte value : body) { exchange.getResponseBody().write(value); exchange.getResponseBody().flush(); }
            exchange.close();
        });
        server.start();
        try {
            UserContext user = new UserContext(); user.setUserId(3L); user.setTenantId(7L); UserContext.set(user);
            var controller = new SearchStreamController("http://127.0.0.1:" + server.getAddress().getPort(), "test-secret");
            var frames = controller.stream("电脑", 20).collectList().block(Duration.ofSeconds(10));
            assertEquals(2, frames.size());
            assertTrue(frames.get(0).data().contains("电脑维修"));
            assertEquals("done", frames.get(1).event());
            assertEquals("7", tenant.get()); assertEquals("test-secret", key.get());
        } finally { UserContext.clear(); server.stop(0); }
    }
}
