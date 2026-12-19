package app.ggrab;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "integration", matches = "true")
class DownloadTest {
    @Test
    @Timeout(90)
    void downloadsAndConvertsLocalVideo(@TempDir Path temp) throws Exception {
        Path source = temp.resolve("sample.mp4");
        var ffmpeg = new ProcessBuilder("ffmpeg", "-loglevel", "error", "-f", "lavfi", "-i",
                "color=s=128x72:d=1", "-f", "lavfi", "-i", "sine=duration=1", "-c:v", "mpeg4",
                "-c:a", "aac", source.toString()).inheritIO().start();
        assertEquals(0, ffmpeg.waitFor());
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] image = java.util.Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw==");
        server.createContext("/pixel.gif", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().set("Content-Type", "image/gif");
                exchange.sendResponseHeaders(200, image.length);
                exchange.getResponseBody().write(image);
            }
        });
        server.createContext("/playlist", request -> {
            try (request) {
                byte[] html = """
                        <html><head><title>Test List</title></head><body>
                        <video src="/first.mp4"></video><video src="/second.mp4"></video>
                        </body></html>
                        """.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                request.getResponseHeaders().set("Content-Type", "text/html");
                request.sendResponseHeaders(200, html.length);
                request.getResponseBody().write(html);
            }
        });
        server.createContext("/", request -> {
            try (request) {
                request.getResponseHeaders().set("Content-Type", "video/mp4");
                request.sendResponseHeaders(200, Files.size(source));
                Files.copy(source, request.getResponseBody());
            }
        });
        server.start();
        try {
            var base = "http://127.0.0.1:" + server.getAddress().getPort();
            var url = base + "/sample.mp4";
            Path destination = temp.resolve("мои файлы");
            assertEquals(0, Main.cli("-o", destination.toString(), base + "/pixel.gif"));
            assertArrayEquals(image, Files.readAllBytes(find(destination.resolve("Галереи"), ".gif")));
            assertEquals(0, Main.cli("-o", destination.toString(), url));
            Path video = find(destination, ".mp4");
            assertEquals(-1L, Files.mismatch(source, video));
            var modified = Files.getLastModifiedTime(video);
            assertEquals(0, Main.cli("-o", destination.toString(), url));
            assertEquals(modified, Files.getLastModifiedTime(video));
            assertEquals(0, Main.cli("--audio", "-o", destination.toString(), url));
            assertEquals(-1L, Files.mismatch(source, video));
            var probe = new ProcessBuilder("ffprobe", "-v", "error", "-show_entries", "stream=codec_name",
                    "-of", "csv=p=0", find(destination, ".mp3").toString()).start();
            assertEquals("mp3", probe.inputReader().readLine());
            assertEquals(0, probe.waitFor());

            Path playlist = destination.resolve("playlist");
            String playlistUrl = base + "/playlist?list=PLdemo";
            Path sync = temp.resolve("sync");
            assertEquals(0, Main.cli("sync", playlistUrl, "-o", sync.toString(), "--dry-run"));
            assertFalse(Files.exists(sync));
            assertEquals(0, Main.cli("sync", playlistUrl, "-o", sync.toString()));
            var original = find(sync, ".mp4");
            var renamed = Files.move(original, original.resolveSibling("new " + original.getFileName()));
            var stamp = Files.getLastModifiedTime(renamed);
            assertEquals(0, Main.cli("sync", "-o", sync.toString()));
            assertEquals(stamp, Files.getLastModifiedTime(renamed));
            assertFalse(Files.exists(original));
            assertTrue(Files.readString(sync.resolve(Sync.LIST)).contains(renamed.getFileName().toString()));
            Files.delete(renamed);
            assertEquals(0, Main.cli("sync", "-o", sync.toString()));
            assertTrue(Files.exists(original));
            assertEquals(0, Main.cli("-o", playlist.toString(), playlistUrl));
            try (var files = Files.walk(playlist)) {
                var videos = files.filter(Files::isRegularFile).sorted().toList();
                assertEquals(2, videos.size());
                assertEquals(videos.get(0).getParent(), videos.get(1).getParent());
                assertTrue(videos.get(0).getFileName().toString().startsWith("001 - "));
                assertTrue(videos.get(1).getFileName().toString().startsWith("002 - "));
            }

            // Use a local HTML playlist as the transport for a recognized playlist URL.
            Path split = destination.resolve("parallel");
            var sourceList = new Media(playlistUrl, Media.Service.YOUTUBE);
            var options = CliOptions.parse(new String[]{"-o", split.toString(), "-j", "2", sourceList.url()});
            var jobs = Batch.plan(List.of(sourceList), options);
            assertEquals(2, jobs.size());
            assertEquals(0, Batch.execute(jobs, options));
            try (var files = Files.walk(split)) {
                var videos = files.filter(Files::isRegularFile).toList();
                assertEquals(2, videos.size());
                for (Path file : videos) {
                    assertEquals(-1L, Files.mismatch(playlist.resolve(split.relativize(file)), file));
                }
            }
        } finally {
            server.stop(0);
        }
    }

    private Path find(Path folder, String ending) throws Exception {
        try (var files = Files.walk(folder)) {
            return files.filter(p -> p.toString().endsWith(ending)).findFirst().orElseThrow();
        }
    }
}
