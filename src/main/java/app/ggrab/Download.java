package app.ggrab;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.function.Consumer;

final class Download {
    private static final boolean WINDOWS = File.separatorChar == '\\';
    private static final Path ENV = environment();
    private volatile boolean cancelled;
    private volatile Process process;

    // The local environment belongs to the project containing target/ggrab.jar.
    private static Path environment() {
        try {
            Path location = Path.of(Download.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path parent = location.getParent();
            if (parent.getFileName() != null && parent.getFileName().toString().equals("target")) {
                parent = parent.getParent();
            }
            return parent.resolve(".venv");
        } catch (java.net.URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    static String executable(String name) {
        Path local = ENV.resolve(WINDOWS ? "Scripts" : "bin").resolve(WINDOWS ? name + ".exe" : name);
        return Files.isRegularFile(local) ? local.toString() : name;
    }

    boolean run(Media media, Path folder, boolean audio, boolean single, Consumer<String> log)
            throws IOException, InterruptedException {
        if (media.service() == Media.Service.YANDEX && media.song() == null) {
            log.accept("Яндекс Музыка · получение списка треков");
            boolean ok = true;
            for (var song : YandexMusic.fetch(media.url())) {
                if (cancelled) return false;
                var track = new Media(media.url(), media.service(), song);
                ok &= run(track, folder, true, false, Parallelism.defaults(track), null, log);
            }
            return ok;
        }
        return run(media, folder, audio, single, Parallelism.defaults(media), null, log);
    }

    boolean run(Media media, Path folder, boolean audio, boolean single, Parallelism parallel, String syncItems, Consumer<String> log)
            throws IOException, InterruptedException {
        log.accept(media.description(audio));
        Files.createDirectories(folder);
        var command = new ArrayList<>(media.command(audio, single, parallel));
        if (syncItems != null) {
            int template = command.indexOf(media.service() == Media.Service.SPOTIFY ? "--output" : "-o") + 1;
            String path = command.get(template);
            command.set(template, path.substring(path.lastIndexOf('/') + 1));
            if (!syncItems.isEmpty()) command.addAll(command.indexOf("--"), java.util.List.of("--playlist-items", syncItems));
        }
        String tool = command.get(0);
        command.set(0, executable(tool));
        Path errors = null;
        if (media.service() == Media.Service.SPOTIFY) {
            // spotDL can return zero when individual tracks have failed.
            errors = Files.createTempFile("ggrab-", ".txt");
            command.add("--save-errors");
            command.add(errors.toString());
        }
        try {
            ProcessBuilder builder = new ProcessBuilder(command).directory(folder.toFile()).redirectErrorStream(true);
            var env = builder.environment();
            env.put("PYTHONUTF8", "1");
            env.put("PYTHONIOENCODING", "utf-8");
            env.put("PYTHONUNBUFFERED", "1");
            Path deno = ENV.resolve("node_modules/@deno/win32-x64");
            if (WINDOWS && Files.isRegularFile(deno.resolve("deno.exe"))) {
                env.put("PATH", deno + File.pathSeparator + System.getenv("PATH"));
            }

            if (cancelled) return false;
            try {
                process = builder.start();
            } catch (IOException e) {
                throw new IOException("Не удалось запустить " + tool + ". Проверьте установку. " + e.getMessage(), e);
            }
            if (cancelled) cancel();
            boolean saved = false;
            try (var reader = process.inputReader(StandardCharsets.UTF_8)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (media.song() != null && line.startsWith("GGRAB_FILE=")) {
                        saved = true;
                        log.accept(line.substring("GGRAB_FILE=".length()));
                    } else log.accept(line);
                }
            }
            int exit = process.waitFor();
            if (cancelled) return false;
            if (media.song() != null) {
                if (!saved) {
                    log.accept("Не удалось сохранить подходящую запись · " + media.song().title());
                    return false;
                }
                // yt-dlp returns 101 after reaching our one-match limit.
                if (exit == 101) exit = 0;
            }
            if (exit != 0 || (errors != null && Files.size(errors) > 0)) {
                log.accept("Не всё удалось скачать. Подробности выше.");
                return false;
            }
            log.accept("Готово · " + folder.toAbsolutePath().normalize());
            return true;
        } finally {
            if (process != null && process.isAlive()) cancel();
            if (errors != null) Files.deleteIfExists(errors);
        }
    }

    void cancel() {
        cancelled = true;
        Process current = process;
        if (current != null && current.isAlive()) {
            var children = current.descendants().toList();
            current.destroyForcibly();
            children.forEach(ProcessHandle::destroyForcibly);
        }
    }
}
