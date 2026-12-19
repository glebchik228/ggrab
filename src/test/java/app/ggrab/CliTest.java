package app.ggrab;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CliTest {
    @ParameterizedTest
    @ValueSource(strings = {"-j 0", "--jobs 9", "--threads many", "-N -1", "--fragments 17",
            "-i", "-o --audio", "-N", "--jobs"})
    void rejectsInvalidArguments(String options) {
        assertThrows(IllegalArgumentException.class, () -> CliOptions.parse(options.split(" ")));
    }

    @Test
    void bannerIsFirstAndPrintedOncePerBatch(@TempDir Path temp) throws Exception {
        Path input = temp.resolve("список ссылок.txt");
        Files.writeString(input, "\uFEFF# comment\n\n  https://youtu.be/a \nhttps://youtu.be/a\n");
        var output = new ByteArrayOutputStream();
        var original = System.out;
        try (var capture = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            System.setOut(capture);
            assertEquals(0, Main.cli("--dry-run", "-i", input.toString(), "open.spotify.com/album/abc"));
        } finally {
            System.setOut(original);
        }
        var text = output.toString(StandardCharsets.UTF_8);
        var intro = Files.readString(Path.of("src/main/resources/cliIntro.txt"));
        assertTrue(text.startsWith(intro));
        assertEquals(0, text.lastIndexOf(intro));
        assertTrue(text.contains("[1/2] YouTube"));
        assertTrue(text.contains("[2/2] Spotify"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"youtube.com/playlist?list=PLabc", "music.youtube.com/playlist?foo=1&list=PLabc",
            "soundcloud.com/artist/sets/demo", "www.pornhub.com/playlist/1234"})
    void splitsExplicitPlaylistsIntoDisjointParts(String url) throws Exception {
        var options = CliOptions.parse(new String[]{"-j", "3", "-N", "6", url});
        var jobs = Batch.plan(List.of(Media.parse(url)), options);
        assertEquals(3, jobs.size());
        for (int i = 0; i < jobs.size(); i++) {
            var job = jobs.get(i);
            var cmd = job.media().command(false, false, job.parallel());
            assertEquals((i + 1) + "::3", cmd.get(cmd.indexOf("--playlist-items") + 1));
            assertEquals("6", cmd.get(cmd.indexOf("--concurrent-fragments") + 1));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"youtu.be/abc?list=PLabc", "youtube.com/watch?v=abc&list=PLabc",
            "youtube.com/playlist?list=RDabc", "on.soundcloud.com/abc", "example.org/song.mp3"})
    void singleUrlsAndMixesNeverRaceForTheSameFile(String url) throws Exception {
        var job = Batch.plan(List.of(Media.parse(url)), CliOptions.parse(new String[]{url}));
        assertEquals(1, job.size());
        assertEquals(1, job.get(0).parallel().workers());
    }

    @Test
    void sharesSlotsBetweenSpotifyAndPlaylist() throws Exception {
        var sources = List.of(Media.parse("open.spotify.com/playlist/abc"), Media.parse("soundcloud.com/a/sets/b"));
        var jobs = Batch.plan(sources, CliOptions.parse(new String[]{"--threads", "6", "example.org"}));
        assertEquals(4, jobs.size());
        var spotify = jobs.get(0);
        var cmd = spotify.media().command(false, false, spotify.parallel());
        assertEquals("3", cmd.get(cmd.indexOf("--threads") + 1));
        assertFalse(cmd.contains("--playlist-items"));
        assertEquals(3, jobs.get(1).parallel().workers());
    }
}
