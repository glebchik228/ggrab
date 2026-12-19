package app.ggrab;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

class SitesTest {
    @ParameterizedTest
    @CsvSource({
            "https://music.yandex.ru/album/42/track/500?utm_source=abc, tracks/500",
            "music.yandex.com/track/123, tracks/123",
            "music.yandex.kz/album/42/, albums/42/with-tracks",
            "music.yandex.ru/users/test/playlists/123, users/test/playlists/123",
            "music.yandex.ru/playlists/ed.aaa-bbb, playlist/ed.aaa-bbb",
            "music.yandex.ru/playlist/lk.123-xyz, playlist/lk.123-xyz",
            "music.yandex.by/artist/123/tracks, artists/123/tracks"
    })
    void yandexPaths(String input, String expected) {
        Media media = Media.parse(input);
        assertEquals(Media.Service.YANDEX, media.service());
        assertTrue(media.audio(false));
        assertEquals(expected, YandexMusic.endpoint(URI.create(media.url())));
        assertNull(URI.create(media.url()).getQuery());
    }

    @ParameterizedTest
    @ValueSource(strings = {"music.yandex.ru/users/../playlists/3", "music.yandex.ru/playlists/..",
            "music.yandex.ru/album/abc", "music.yandex.ru/track/abc"})
    void rejectsUnsupportedPaths(String value) {
        assertThrows(IllegalArgumentException.class, () -> Media.parse(value));
    }

    @Test
    void yandexTracksPreserveOrderAndUseSafeOutput() {
        var songs = new ArrayList<YandexMusic.Song>();
        String track = """
                {"id":"42","title":"A: B","artists":[{"name":"Artist"}],"durationMs":193000}
                """;
        YandexMusic.append(JsonParser.parseString("""
                {"title":"../Unsafe%%","tracks":[{"track":null},{"track":%s}]}
                """.formatted(track)), songs);
        assertEquals(1, songs.size());
        var song = songs.get(0);
        assertEquals(2, song.number());
        assertEquals("Artist - A: B", song.title());
        assertFalse(song.template().contains("../"));
        assertTrue(song.template().contains("002 - Artist - A_ B [YM-42]"));
        var cmd = new Media("https://music.yandex.ru/track/42", Media.Service.YANDEX, song).command(false, false);
        assertEquals("ytsearch3:Artist - A: B audio", cmd.get(cmd.size() - 1));
        assertTrue(cmd.contains("!is_live & duration >= 184 & duration <= 202"));
        assertTrue(cmd.contains("--max-downloads"));
        assertTrue(cmd.contains("mp3"));
        songs.clear();
        YandexMusic.append(JsonParser.parseString("{\"title\":\"Album\",\"volumes\":[[" + track + "],[" + track + "]]}"), songs);
        assertEquals(2, songs.get(1).number());
    }

    @ParameterizedTest
    @CsvSource({
            "vkvideo.ru/video-1_2, VK Видео, yt-dlp",
            "t.me/demo/1, Telegram, yt-dlp",
            "vm.tiktok.com/abc, TikTok, yt-dlp",
            "www.instagram.com/reel/abc, Instagram, yt-dlp",
            "artist.bandcamp.com/album/example, Bandcamp, yt-dlp",
            "www.pixiv.net/artworks/123, Pixiv, gallery-dl",
            "unsplash.com/photos/abcdef, Unsplash, gallery-dl",
            "music.yandex.ru.example.org/album/42, yt-dlp, yt-dlp"
    })
    void siteRouting(String input, String label, String tool) {
        var media = Media.parse(input);
        assertTrue(media.description(false).startsWith(label));
        assertEquals(tool, media.command(false, false).get(0));
    }

    @Test
    void galleryOverrideAndAudioDefaults() {
        assertEquals("gallery-dl", Media.parse("instagram.com/p/post", true).command(false, false).get(0));
        assertTrue(Media.parse("mixcloud.com/user/song").command(false, false).contains("mp3"));
        assertFalse(Media.parse("rutube.ru/video/demo").command(false, false).contains("mp3"));
        assertThrows(IllegalArgumentException.class, () -> CliOptions.parse(new String[]{"--gallery", "--audio", "example.org"}));
    }
}
