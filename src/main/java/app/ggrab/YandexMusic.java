package app.ggrab;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

final class YandexMusic {
    private static final String API = "https://api.music.yandex.net/";
    private static final Pattern TRACK = Pattern.compile("/(?:album/\\d+/)?track/(\\d+)");
    private static final Pattern ALBUM = Pattern.compile("/album/(\\d+)");
    private static final Pattern PLAYLIST = Pattern.compile("/playlists?/([a-zA-Z0-9._-]+)");
    private static final Pattern USER_LIST = Pattern.compile("/users/([\\p{L}0-9_@.-]+)/playlists/(\\d+)");
    private static final Pattern ARTIST = Pattern.compile("/artist/(\\d+)(?:/tracks)?");

    static String endpoint(URI uri) {
        String path = uri.getPath().replaceFirst("/$", "");
        var match = TRACK.matcher(path);
        if (match.matches()) return "tracks/" + match.group(1);
        match = ALBUM.matcher(path);
        if (match.matches()) return "albums/" + match.group(1) + "/with-tracks";
        match = USER_LIST.matcher(path);
        if (match.matches() && !match.group(1).matches("\\.+")) return path.substring(1);
        match = PLAYLIST.matcher(path);
        if (match.matches() && !match.group(1).matches("\\.+")) return "playlist/" + match.group(1);
        match = ARTIST.matcher(path);
        if (match.matches()) return "artists/" + match.group(1) + "/tracks";
        throw new IllegalArgumentException("Яндекс Музыка — нужна ссылка на трек, альбом, плейлист или исполнителя.");
    }

    record Song(String id, String title, String collection, int number, int seconds) {
        String template() {
            String prefix = number == 0 ? "" : "%03d - ".formatted(number);
            return "MP3/Яндекс Музыка/" + safe(collection, 45) + "/" + prefix
                    + safe(title, 88) + " [YM-" + id + "].%(ext)s";
        }

        private static String safe(String value, int length) {
            String clean = value.replaceAll("[\\\\/:*?\"<>|%\\p{Cntrl}]", "_").strip();
            clean = clean.substring(0, clean.offsetByCodePoints(0, Math.min(length, clean.codePointCount(0, clean.length()))))
                    .replaceAll("[. ]+$", "");
            if (clean.isBlank() || clean.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?")) return "_" + clean;
            return clean;
        }

        String filter() {
            int delta = Math.min(20, Math.max(4, seconds / 20));
            return "!is_live & duration >= " + Math.max(1, seconds - delta) + " & duration <= " + (seconds + delta);
        }
    }

    static List<Song> fetch(String url) throws IOException, InterruptedException {
        String endpoint = endpoint(URI.create(url));
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        var songs = new ArrayList<Song>();
        for (int page = 0; ; page++) {
            String query = endpoint.startsWith("artists/") ? "?page-size=100&page=" + page : "";
            var request = HttpRequest.newBuilder(URI.create(API + endpoint + query))
                    .timeout(Duration.ofSeconds(25)).header("Accept", "application/json").build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString(java.nio.charset.StandardCharsets.UTF_8));
            if (response.statusCode() != 200)
                throw new IOException("Каталог недоступен (HTTP " + response.statusCode() + "). Проверьте публичность ссылки.");
            try {
                JsonElement data = JsonParser.parseString(response.body()).getAsJsonObject().get("result");
                append(data, songs);
                if (query.isEmpty()) break;
                var pager = data.getAsJsonObject().getAsJsonObject("pager");
                if (pager == null || (page + 1L) * 100 >= pager.get("total").getAsLong()) break;
            } catch (RuntimeException e) {
                throw new IOException("Не удалось прочитать данные каталога.", e);
            }
        }
        if (songs.isEmpty()) throw new IOException("Нет доступных треков с названием и длительностью.");
        return songs;
    }

    static void append(JsonElement data, List<Song> songs) {
        if (data.isJsonArray()) {
            addTrack(data.getAsJsonArray().get(0), "Отдельные", 0, songs);
            return;
        }
        var result = data.getAsJsonObject();
        int index = songs.isEmpty() ? 0 : songs.get(songs.size() - 1).number();
        String name = string(result, "title");
        if (result.has("volumes")) {
            for (var disc : result.getAsJsonArray("volumes"))
                for (var track : disc.getAsJsonArray()) addTrack(track, name, ++index, songs);
        } else {
            for (var entry : result.getAsJsonArray("tracks")) {
                if (entry.isJsonNull()) { index++; continue; }
                var item = entry.getAsJsonObject();
                addTrack(item.has("track") ? item.get("track") : item, name, ++index, songs);
            }
        }
    }

    private static void addTrack(JsonElement entry, String collection, int number, List<Song> songs) {
        if (entry == null || entry.isJsonNull()) return;
        var track = entry.getAsJsonObject();
        String id = string(track, "id");
        String title = string(track, "title");
        if (!id.matches("\\d+") || title.isBlank() || !track.has("artists") || !track.has("durationMs")) return;
        String artists = track.getAsJsonArray("artists").asList().stream()
                .map(item -> string(item.getAsJsonObject(), "name")).filter(s -> !s.isBlank())
                .collect(Collectors.joining(", "));
        int seconds = track.get("durationMs").getAsInt() / 1000;
        if (artists.isBlank() || seconds <= 0) return;
        String version = string(track, "version");
        if (!version.isBlank()) title += " (" + version + ")";
        songs.add(new Song(id, artists + " - " + title, collection.isBlank() ? artists : collection, number, seconds));
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString().strip() : "";
    }
}
