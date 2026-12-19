package app.ggrab;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class MediaTest {
    @ParameterizedTest
    @CsvSource({
            "https://www.youtube.com/playlist?list=PLabc, YOUTUBE, false",
            "youtu.be/abcd?list=PL123, YOUTUBE, false",
            "https://music.youtube.com/watch?v=abc, MUSIC, true",
            "https://SOUNDCLOUD.com/artist/sets/live, SOUNDCLOUD, true",
            "https://on.soundcloud.com/abc, SOUNDCLOUD, true",
            "https://open.spotify.com/intl-ru/playlist/ABcd12?si=x, SPOTIFY, true",
            "https://open.spotify.com/album/abc, SPOTIFY, true",
            "spotify.link/abc, SPOTIFY, true",
            "https://www.pornhub.com/view_video.php?viewkey=test, PORNHUB, false",
            "https://de.pornhub.com/playlist/123, PORNHUB, false",
            "https://soundcloud.com.example.org/test, OTHER, false",
            "https://example.org/open.spotify.com/track/id, OTHER, false"
    })
    void detectsByDomain(String url, Media.Service service, boolean mp3) {
        Media media = Media.parse(url);
        assertEquals(service, media.service());
        assertEquals(mp3, media.audio(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "песня", "-o", "file:///C:/test.mp3", "ftp://example.com/song",
            "https://spotify.com@other.example/video", "https://open.spotify.com/artist/abc", "https://bad url.com"})
    void rejectsInvalidInput(String url) {
        assertThrows(IllegalArgumentException.class, () -> Media.parse(url));
    }

    @Test
    void routesSpotifyToSpotdlAndRemovesTracking() {
        var media = Media.parse("open.spotify.com/intl-ru/playlist/abc123?si=token");
        var cmd = media.command(false, false);
        assertEquals("spotdl", cmd.get(0));
        assertEquals("https://open.spotify.com/playlist/abc123", cmd.get(2));
        assertTrue(cmd.get(cmd.indexOf("--output") + 1).contains("{list-position}"));
        assertFalse(Media.parse("open.spotify.com/track/xyz").command(false, false).toString().contains("{list-name}"));
    }

    @Test
    void preservesQueryAsOneArgumentAndSelectsFormat() {
        String url = "https://youtube.com/watch?v=abcd&list=PLabc&t=42";
        var media = Media.parse(url);
        var video = media.command(false, false);
        assertEquals("yt-dlp", video.get(0));
        assertTrue(video.contains("--yes-playlist"));
        assertFalse(video.contains("-x"));
        assertEquals("--", video.get(video.size() - 2));
        assertEquals(url, video.get(video.size() - 1));
        var audio = media.command(true, true);
        assertTrue(audio.contains("--no-playlist"));
        assertTrue(audio.contains("mp3"));
        assertTrue(Media.parse("soundcloud.com/user/song").command(false, false).contains("-x"));
    }

    @Test
    void dryRunDoesNotCreateFiles(@TempDir Path temp) throws Exception {
        var folder = temp.resolve("музыка и видео");
        assertEquals(0, Main.cli("-o", folder.toString(), "--dry-run", "youtu.be/example", "spotify.link/example"));
        assertFalse(Files.exists(folder));
        assertEquals(1, Main.cli("--dry-run", "bad", "youtu.be/example"));
        assertThrows(IllegalArgumentException.class, () -> Main.cli("--output"));
        assertThrows(IllegalArgumentException.class, () -> Main.cli("--unknown"));
    }
}
