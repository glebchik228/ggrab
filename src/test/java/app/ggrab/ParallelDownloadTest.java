package app.ggrab;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "integration", matches = "true")
class ParallelDownloadTest {
    @Test
    @Timeout(120)
    void measuresConcurrentRequestsForHlsAndSeparateLinks(@TempDir Path temp) throws Exception {
        var ffmpeg = new ProcessBuilder("ffmpeg", "-loglevel", "error", "-f", "lavfi", "-i",
                "color=s=128x72:r=25:d=8", "-c:v", "libx264", "-g", "25", "-f", "hls",
                "-hls_time", "1", "-hls_list_size", "0", "video.m3u8")
                .directory(temp.toFile()).inheritIO().start();
        assertEquals(0, ffmpeg.waitFor());

        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var handlers = Executors.newCachedThreadPool();
        server.setExecutor(handlers);
        var active = new AtomicInteger();
        var peak = new AtomicInteger();
        var requests = new AtomicInteger();
        server.createContext("/", exchange -> {
            String name = exchange.getRequestURI().getPath().substring(1);
            boolean segment = name.matches("video[0-7]\\.ts");
            if (segment) {
                requests.incrementAndGet();
                peak.accumulateAndGet(active.incrementAndGet(), Math::max);
                LockSupport.parkNanos(250_000_000L);
            }
            try (exchange) {
                Path file = temp.resolve(segment ? name : "video.m3u8");
                exchange.getResponseHeaders().set("Content-Type", segment ? "video/mp2t" : "application/vnd.apple.mpegurl");
                exchange.sendResponseHeaders(200, Files.size(file));
                Files.copy(file, exchange.getResponseBody());
            } finally {
                if (segment) active.decrementAndGet();
            }
        });
        server.start();
        try {
            var base = "http://127.0.0.1:" + server.getAddress().getPort();
            for (int n : new int[]{1, 4}) {
                peak.set(0);
                requests.set(0);
                Path out = temp.resolve("fragments-" + n);
                long started = System.nanoTime();
                assertEquals(0, Main.cli("-N", "" + n, "-o", out.toString(), base + "/video.m3u8"));
                System.out.printf("HLS N=%d peak=%d elapsed=%d ms%n", n, peak.get(), (System.nanoTime() - started) / 1_000_000);
                assertEquals(8, requests.get());
                assertEquals(n, peak.get());
                try (var files = Files.walk(out)) {
                    assertEquals(1, files.filter(Files::isRegularFile).count());
                }
            }

            peak.set(0);
            requests.set(0);
            var batch = temp.resolve("batch");
            assertEquals(0, Main.cli("-j", "2", "-N", "1", "-o", batch.toString(),
                    base + "/first.m3u8", base + "/second.m3u8", base + "/first.m3u8"));
            assertEquals(2, peak.get());
            assertEquals(16, requests.get());
            try (var files = Files.walk(batch)) {
                assertEquals(2, files.filter(Files::isRegularFile).count());
            }
        } finally {
            server.stop(0);
            handlers.shutdownNow();
        }
    }
}
