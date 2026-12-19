package app.ggrab;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

final class Batch {
    record Job(Media media, Parallelism parallel, String syncItems) {
        Job(Media media, Parallelism parallel) { this(media, parallel, null); }
        String details() {
            if (media.service() == Media.Service.SPOTIFY) return "потоков spotDL " + parallel.workers();
            if (media.service() == Media.Service.GALLERY) return "gallery-dl";
            String part = parallel.workers() == 1 ? "" : "часть " + parallel.part() + "/" + parallel.workers() + " · ";
            return part + "параллельных фрагментов до " + parallel.fragments();
        }
    }

    static List<Job> plan(List<Media> sources, CliOptions options) {
        var jobs = new ArrayList<Job>();
        int share = Math.max(1, options.jobs() / sources.size());
        for (Media media : sources) {
            boolean spotify = media.service() == Media.Service.SPOTIFY;
            int workers = spotify || (media.playlist() && !options.single()) ? share : 1;
            int processes = spotify ? 1 : workers;
            for (int part = 1; part <= processes; part++) {
                jobs.add(new Job(media, new Parallelism(workers, part, options.fragments())));
            }
        }
        return jobs;
    }

    static int run(CliOptions options) throws InterruptedException {
        var unique = new LinkedHashSet<Media>();
        int result = 0;
        for (String url : options.urls()) {
            try {
                var media = Media.parse(url, options.gallery());
                if (options.audio() && media.service() == Media.Service.GALLERY)
                    throw new IllegalArgumentException("Для изображений и галерей режим --audio недоступен.");
                unique.add(media);
            } catch (IllegalArgumentException ex) {
                System.err.println(ex.getMessage());
                result = 1;
            }
        }
        if (unique.isEmpty()) return 1;
        var sources = new LinkedHashSet<Media>();
        for (var media : unique) {
            if (media.service() == Media.Service.YANDEX && !options.dryRun()) {
                try {
                    System.out.println("Яндекс Музыка · получение списка треков");
                    for (var song : YandexMusic.fetch(media.url())) {
                        if (options.listTracks()) System.out.println(Math.max(1, song.number()) + " · " + song.title() + " · " + song.seconds() + " с");
                        else sources.add(new Media(media.url(), media.service(), song));
                    }
                } catch (IOException e) {
                    System.err.println("Яндекс Музыка · " + (e.getMessage() == null ? "проверьте соединение с каталогом." : e.getMessage()));
                    result = 1;
                }
            } else if (options.listTracks()) {
                System.err.println("--list-tracks поддерживает ссылки Яндекс Музыки.");
                result = 1;
            } else {
                sources.add(media);
            }
        }
        if (sources.isEmpty()) return result;
        int downloads = execute(plan(List.copyOf(sources), options), options);
        return Math.max(result, downloads);
    }

    static int execute(List<Job> jobs, CliOptions options) throws InterruptedException {
        int result = 0;
        var tasks = new ArrayList<Callable<Boolean>>();
        var downloads = new ArrayList<Download>();
        for (int i = 0; i < jobs.size(); i++) {
            Job job = jobs.get(i);
            String prefix = jobs.size() == 1 ? "" : "[" + (i + 1) + "/" + jobs.size() + "] ";
            Consumer<String> log = line -> System.out.println(prefix + line);
            if (options.dryRun()) {
                log.accept(job.media().description(options.audio()) + " · " + job.details() + " → " + options.folder());
                continue;
            }

            var download = new Download();
            downloads.add(download);
            tasks.add(() -> {
                try {
                    return download.run(job.media(), options.folder(), options.audio(), options.single(), job.parallel(), job.syncItems(), log);
                } catch (IOException e) {
                    System.err.println(prefix + e.getMessage());
                    return false;
                }
            });
        }
        if (tasks.isEmpty()) return result;

        var pool = Executors.newFixedThreadPool(Math.min(options.jobs(), tasks.size()));
        Thread stop = new Thread(() -> downloads.forEach(Download::cancel));
        Runtime.getRuntime().addShutdownHook(stop);
        try {
            for (var future : pool.invokeAll(tasks)) {
                try {
                    if (!future.get()) result = 1;
                } catch (ExecutionException e) {
                    System.err.println("Ошибка загрузки. " + e.getCause().getMessage());
                    result = 1;
                }
            }
        } finally {
            pool.shutdownNow();
            downloads.forEach(Download::cancel);
            Runtime.getRuntime().removeShutdownHook(stop);
        }
        return result;
    }
}
