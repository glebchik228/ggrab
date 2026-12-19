package app.ggrab;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

record Media(String url, Service service, YandexMusic.Song song) {
    Media(String url, Service service) {
        this(url, service, null);
    }

    enum Service {
        YOUTUBE("YouTube"), MUSIC("YouTube Music"), SOUNDCLOUD("SoundCloud"),
        SPOTIFY("Spotify"), PORNHUB("Pornhub"), YANDEX("Яндекс Музыка"),
        AUDIO("Аудио"), VIDEO("Видео"), GALLERY("gallery-dl"), OTHER("yt-dlp");

        final String label;
        Service(String label) { this.label = label; }
    }

    private static final Pattern SPOTIFY_PATH = Pattern.compile(
            "/(?:intl-[a-zA-Z-]+/)?(?:embed/)?(track|playlist|album)/([a-zA-Z0-9]+)/?");

    static Media parse(String input) {
        return parse(input, false);
    }

    static Media parse(String input, boolean gallery) {
        String url = input.strip();
        if (!url.contains("://")) url = "https://" + url;
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Проверьте ссылку. Нужен один HTTP(S) адрес.");
        }
        if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                || uri.getHost() == null || uri.getUserInfo() != null
                || !(uri.getHost().contains(".") || uri.getHost().contains(":") || uri.getHost().equals("localhost"))) {
            throw new IllegalArgumentException("Укажите ссылку HTTP(S) без логина и пароля.");
        }

        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (gallery || uri.getPath().matches("(?i).*\\.(?:jpe?g|png|gif|webp|avif|heic|bmp)$"))
            return new Media(url, Service.GALLERY);
        var type = SiteCatalog.lookup(host).service();
        if (type == Service.YANDEX) {
            YandexMusic.endpoint(uri);
            return new Media("https://music.yandex.ru" + uri.getRawPath(), type);
        }
        if (type == Service.SPOTIFY && !host.equals("spotify.link")) {
            var match = SPOTIFY_PATH.matcher(uri.getPath());
            if (!match.matches()) throw new IllegalArgumentException("Spotify поддерживает треки, альбомы и плейлисты.");
            return new Media("https://open.spotify.com/" + match.group(1) + "/" + match.group(2), Service.SPOTIFY);
        }
        if (host.equals("spotify.link"))
            return new Media("https://spotify.link" + uri.getRawPath(), Service.SPOTIFY);
        if (host.equals("telegram.me")) url = "https://t.me" + uri.getRawPath();
        return new Media(url, type);
    }

    boolean audio(boolean forceAudio) {
        return switch (service) {
            case AUDIO, SPOTIFY, SOUNDCLOUD, MUSIC, YANDEX -> true;
            default -> forceAudio;
        };
    }

    boolean youtube() {
        return service == Service.YOUTUBE || service == Service.MUSIC;
    }

    // Split only explicit collection URLs. A watch link or redirect may resolve
    // to one video, in which case every worker would write the same file.
    boolean playlist() {
        URI uri = URI.create(url);
        String path = uri.getPath();
        return switch (service) {
            case YOUTUBE, MUSIC -> path.equals("/playlist") && uri.getRawQuery() != null
                    && uri.getRawQuery().matches("(?:.*&)?list=(?!RD)[^&]+(?:&.*)?");
            case SOUNDCLOUD -> path.matches("/[^/]+/sets/[^/]+/?");
            case PORNHUB -> path.matches("/playlist/[0-9]+/?");
            default -> false;
        };
    }

    String description(boolean forceAudio) {
        var site = SiteCatalog.lookup(URI.create(url).getHost().toLowerCase(Locale.ROOT));
        String label = site.service() == Service.OTHER ? service.label : site.name();
        if (service == Service.GALLERY && !forceAudio) return label + " · галерея";
        if (song != null) label += " · " + song.title();
        return label + (service == Service.SPOTIFY || service == Service.YANDEX ? " → поиск на YouTube" : "")
                + (audio(forceAudio) ? " · MP3" : " · лучший доступный формат");
    }

    List<String> command(boolean forceAudio, boolean single) {
        return command(forceAudio, single, Parallelism.defaults(this));
    }

    List<String> command(boolean forceAudio, boolean single, Parallelism parallel) {
        if (service == Service.GALLERY && !forceAudio)
            return List.of("gallery-dl", "--config-ignore", "--no-colors", "-d", "Галереи", "--", url);
        if (service == Service.YANDEX && song == null)
            throw new IllegalStateException("Сначала нужно получить треки Яндекс Музыки.");
        if (service == Service.SPOTIFY) {
            String prefix = url.contains("/playlist/") || url.contains("/album/")
                    ? "MP3/{list-name}/{list-position} - " : "MP3/Отдельные/";
            return List.of("spotdl", "download", url, "--format", "mp3", "--overwrite", "skip",
                    "--threads", String.valueOf(parallel.workers()),
                    "--simple-tui", "--print-errors", "--output", prefix + "{artists} - {title} [{track-id}].{output-ext}");
        }

        // Keep conversion intermediates away from any previously downloaded video.
        String prefix = audio(forceAudio) ? "MP3/" : "";
        var args = new ArrayList<>(List.of("yt-dlp", "--ignore-config", "--newline", "--no-overwrites",
                "--progress-delta", "0.5",
                "--concurrent-fragments", String.valueOf(parallel.fragments()),
                "--windows-filenames", "--no-colors", "--encoding", "utf-8",
                single && youtube() ? "--no-playlist" : "--yes-playlist",
                "-o", song != null ? song.template() :
                    prefix + "%(playlist_title,playlist|Отдельные).52s/%(playlist_index&{:03d} - |)s%(title).90s [%(id).32s].%(ext)s"));
        if (song != null) {
            args.addAll(List.of("--match-filters", song.filter(), "--max-downloads", "1",
                    "--no-simulate", "--no-quiet", "--print", "after_move:GGRAB_FILE=%(filepath)s"));
        }
        if (parallel.workers() > 1) {
            args.addAll(List.of("--playlist-items", parallel.part() + "::" + parallel.workers()));
        }
        if (audio(forceAudio)) {
            args.addAll(List.of("-x", "--audio-format", "mp3", "--audio-quality", "0", "--add-metadata"));
        }
        args.add("--");
        args.add(song == null ? url : "ytsearch3:" + song.title() + " audio");
        return args;
    }
}
