package app.ggrab;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

record CliOptions(Path folder, boolean audio, boolean single, boolean dryRun,
                  int jobs, int fragments, boolean gallery, boolean listTracks, List<String> urls) {
    static CliOptions parse(String[] args) throws IOException {
        return parse(args, false);
    }

    static CliOptions parse(String[] args, boolean sync) throws IOException {
        boolean audio = false, single = false, dryRun = false, gallery = false, listTracks = false;
        int jobs = Parallelism.DEFAULT_JOBS;
        int fragments = Parallelism.DEFAULT_FRAGMENTS;
        Path folder = Path.of("downloads");
        List<String> urls = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "-a", "--audio" -> audio = true;
                case "--single" -> single = true;
                case "--dry-run" -> dryRun = true;
                case "--gallery" -> gallery = true;
                case "--list-tracks" -> listTracks = true;
                case "-o", "--output" -> folder = Path.of(value(args, ++i));
                case "-j", "--jobs", "--threads" -> jobs = number(args, ++i, 8);
                case "-N", "--fragments" -> fragments = number(args, ++i, 16);
                case "-i", "--input" -> {
                    String file = value(args, ++i);
                    if (file.equals("-")) {
                        readUrls(new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)), urls);
                    } else {
                        try (var reader = Files.newBufferedReader(Path.of(file))) {
                            readUrls(reader, urls);
                        }
                    }
                }
                default -> {
                    if (args[i].startsWith("-")) throw new IllegalArgumentException("Неизвестный параметр " + args[i]);
                    urls.add(args[i]);
                }
            }
        }
        if (!sync && urls.isEmpty()) throw new IllegalArgumentException("Укажите ссылку или список ссылок. Справка — ggrab --help");
        if (gallery && (audio || listTracks) || listTracks && dryRun)
            throw new IllegalArgumentException("Проверьте совместимость --gallery, --audio, --list-tracks и --dry-run.");
        return new CliOptions(folder, audio, single, dryRun, jobs, fragments, gallery, listTracks, urls);
    }

    private static String value(String[] args, int i) {
        if (i >= args.length || args[i].isBlank() || (args[i].startsWith("-") && !args[i].equals("-"))) {
            throw new IllegalArgumentException("Нужно значение для " + args[i - 1]);
        }
        return args[i];
    }

    private static int number(String[] args, int i, int max) {
        String value = value(args, i);
        try {
            int n = Integer.parseInt(value);
            if (n >= 1 && n <= max) return n;
        } catch (NumberFormatException ignored) {
            // Report the same range for non-numeric and out-of-range values.
        }
        throw new IllegalArgumentException(args[i - 1] + " принимает целое число от 1 до " + max);
    }

    private static void readUrls(BufferedReader reader, List<String> urls) throws IOException {
        String line;
        while ((line = reader.readLine()) != null) {
            line = line.replaceFirst("^\uFEFF", "").strip();
            if (!line.isEmpty() && !line.startsWith("#")) urls.add(line);
        }
    }
}
