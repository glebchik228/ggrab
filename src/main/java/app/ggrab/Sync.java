package app.ggrab;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

final class Sync {
    static final String STATE = ".ggrab-sync.json";
    static final String LIST = "ggrab.m3u8";
    private static final String ARCHIVE = ".ggrab-archive";
    private static final Gson JSON = new Gson();
    private static final Pattern FILE = Pattern.compile(".*\\[([^\\[\\]]+)]\\.([a-zA-Z0-9]+)$");
    private static final Set<String> VIDEO = Set.of("mp4","mkv","webm","mov","avi","flv","m4v","ts","m4a","opus","ogg","aac","flac","wav");

    record State(String url, boolean audio, Set<String> ids) {}
    record Entry(String id, String title, int position, Media media) {}

    static int run(String[] args) throws IOException, InterruptedException {
        var flags = new ArrayList<>(Arrays.asList(args));
        boolean archive = flags.remove("--archive-removed");
        if (!flags.contains("-o") && !flags.contains("--output") && Files.isRegularFile(Path.of(STATE)))
            flags.addAll(List.of("-o", "."));
        var options = CliOptions.parse(flags.toArray(String[]::new), true);
        if (options.urls().size() > 1 || options.gallery() || options.single() || options.listTracks())
            throw new IllegalArgumentException("Для sync укажите один плейлист и папку через -o.");
        Path folder = options.folder().toAbsolutePath().normalize();
        Path stateFile = folder.resolve(STATE);
        State old = null;
        if (Files.exists(stateFile)) {
            try {
                old = JSON.fromJson(Files.readString(stateFile), State.class);
                if (old == null || old.ids == null || old.url == null) throw new IllegalArgumentException();
            } catch (RuntimeException e) {
                throw new IOException("Повреждён файл " + stateFile, e);
            }
        } else if (Files.exists(folder.resolve(LIST))) {
            throw new IOException("В папке уже есть сторонний " + LIST + ". Выберите другую папку.");
        }
        if (options.urls().isEmpty() && old == null)
            throw new IllegalArgumentException("Первый запуск — ggrab sync \"ССЫЛКА\" -o \"ПАПКА\"");
        Media source = Media.parse(options.urls().isEmpty() ? old.url : options.urls().get(0));
        boolean audio = source.audio(options.audio() || old != null && old.audio);
        if (old != null && (!old.url.equals(source.url()) || old.audio != audio))
            throw new IllegalArgumentException("Эта папка связана с другим плейлистом или форматом. Выберите другую папку.");
        if (source.service() == Media.Service.GALLERY) throw new IllegalArgumentException("Нужен музыкальный или видеоплейлист.");
        System.out.println("Сверяю " + source.description(audio) + " · " + folder);
        var entries = read(source);
        var effective = new CliOptions(folder, audio, false, options.dryRun(), options.jobs(), options.fragments(),
                false, false, List.of(source.url()));
        return update(source, entries, effective, old, archive);
    }

    static int update(Media source, List<Entry> entries, CliOptions options, State old, boolean archive)
            throws IOException, InterruptedException {
        if (entries.isEmpty()) throw new IOException("Пустой или недоступный плейлист. Изменений нет.");
        var folder = options.folder();
        var local = scan(folder, options.audio());
        var ids = new LinkedHashSet<String>();
        var missing = new ArrayList<Entry>();
        for (var entry : entries) {
            if (ids.add(entry.id) && !local.containsKey(entry.id)) {
                missing.add(entry);
                System.out.println("+ " + entry.title);
            }
        }
        var removed = new LinkedHashSet<String>();
        if (old != null) removed.addAll(old.ids);
        removed.removeAll(ids);
        removed.retainAll(local.keySet());
        for (String id : removed) System.out.println((archive ? "В архив · " : "Оставить · ") + local.get(id).getFileName());
        System.out.printf("В списке %d · уже есть %d · скачать %d · выбыли %d%n",
                entries.size(), ids.size() - missing.size(), missing.size(), removed.size());
        if (options.dryRun()) return 0;
        Files.createDirectories(folder);
        if (!missing.isEmpty()) {
            int result = Batch.execute(jobs(source, missing, options), options);
            local = scan(folder, options.audio());
            if (result != 0 || !local.keySet().containsAll(ids)) {
                System.err.println("Загрузка неполная. Старый список сохранён, повторите sync с исходной ссылкой.");
                return 1;
            }
        }
        var list = new StringBuilder("#EXTM3U\n");
        for (var item : entries) list.append("./").append(local.get(item.id).getFileName()).append('\n');
        if (archive && !removed.isEmpty()) {
            var dir = folder.resolve(ARCHIVE);
            if (Files.isSymbolicLink(dir)) throw new IOException("Архив не должен быть ссылкой.");
            Files.createDirectories(dir);
            for (String id : removed) {
                Path file = local.get(id);
                Path to = dir.resolve(file.getFileName());
                if (Files.exists(to)) to = dir.resolve(UUID.randomUUID() + "-" + file.getFileName());
                Files.move(file, to);
            }
        }
        write(folder.resolve(STATE), JSON.toJson(new State(source.url(), options.audio(), ids)));
        write(folder.resolve(LIST), list.toString());
        System.out.println("Обновлён " + folder.resolve(LIST));
        return 0;
    }

    private static void write(Path path, String content) throws IOException {
        var tmp = Files.createTempFile(path.getParent(), ".sync-", ".tmp");
        try {
            Files.writeString(tmp, content);
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static Map<String, Path> scan(Path folder, boolean audio) throws IOException {
        var files = new HashMap<String, Path>();
        if (!Files.exists(folder)) return files;
        try (var paths = Files.list(folder)) {
            for (var path : paths.sorted().toList()) {
                var match = FILE.matcher(path.getFileName().toString());
                if (!match.matches() || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) == 0) continue;
                String ext = match.group(2).toLowerCase(Locale.ROOT);
                // yt-dlp replaces Windows-reserved punctuation with full-width characters.
                String id = java.text.Normalizer.normalize(match.group(1), java.text.Normalizer.Form.NFKC);
                if (audio ? ext.equals("mp3") : VIDEO.contains(ext)) files.putIfAbsent(id, path);
            }
        }
        return files;
    }

    private static List<Batch.Job> jobs(Media source, List<Entry> missing, CliOptions options) {
        var jobs = new ArrayList<Batch.Job>();
        var parallel = new Parallelism(1, 1, options.fragments());
        if (source.service() == Media.Service.SPOTIFY || source.service() == Media.Service.YANDEX) {
            for (Entry entry : missing) jobs.add(new Batch.Job(entry.media, parallel, ""));
        } else {
            int size = Math.min(100, (missing.size() + options.jobs() - 1) / options.jobs());
            for (int i = 0; i < missing.size(); i += size) {
                var positions = new StringJoiner(",");
                for (int j = i; j < Math.min(i + size, missing.size()); j++)
                    positions.add(String.valueOf(missing.get(j).position));
                jobs.add(new Batch.Job(source, parallel, positions.toString()));
            }
        }
        return jobs;
    }

    private static List<Entry> read(Media source) throws IOException, InterruptedException {
        if (source.service() == Media.Service.YANDEX) {
            return YandexMusic.fetch(source.url()).stream().map(song -> new Entry("YM-" + song.id(), song.title(),
                    song.number(), new Media(source.url(), source.service(), song))).toList();
        }
        boolean spotify = source.service() == Media.Service.SPOTIFY;
        var cmd = spotify
                ? List.of(Download.executable("spotdl"), "save", source.url(), "--save-file", "-", "--log-level", "ERROR", "--simple-tui")
                : List.of(Download.executable("yt-dlp"), "--ignore-config", "--flat-playlist", "--dump-single-json",
                          "--yes-playlist", "--encoding", "utf-8", "--", source.url());
        var builder = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.INHERIT);
        builder.environment().put("PYTHONUTF8", "1");
        builder.environment().put("PYTHONIOENCODING", "utf-8");
        var process = builder.start();
        var stop = new Thread(() -> {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        });
        Runtime.getRuntime().addShutdownHook(stop);
        try (var input = process.getInputStream()) {
            var text = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            if (process.waitFor() != 0) throw new IOException("Не удалось получить плейлист.");
            JsonElement data = JsonParser.parseString(text);
            var items = spotify ? data.getAsJsonArray() : data.getAsJsonObject().getAsJsonArray("entries");
            if (items == null) throw new IOException("Укажите ссылку на плейлист.");
            var result = new ArrayList<Entry>();
            for (JsonElement element : items) {
                var obj = element.getAsJsonObject();
                String id = obj.get(spotify ? "song_id" : "id").getAsString();
                if (id.isBlank()) throw new IOException("У записи отсутствует ID.");
                var title = obj.get(spotify ? "name" : "title");
                var media = spotify ? Media.parse("https://open.spotify.com/track/" + id) : source;
                result.add(new Entry(id, title == null || title.isJsonNull() ? id : title.getAsString(), result.size() + 1, media));
            }
            return result;
        } catch (RuntimeException ex) {
            throw new IOException("Неполные данные плейлиста. Папка не изменена.", ex);
        } finally {
            if (process.isAlive()) stop.run();
            Runtime.getRuntime().removeShutdownHook(stop);
        }
    }
}
