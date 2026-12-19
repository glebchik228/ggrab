package app.ggrab;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class Main {
    static final String INTRO = readIntro();
    private static final String HELP = """
            ggrab [параметры] "ССЫЛКА" ["ССЫЛКА" ...]
            ggrab -i links.txt [-j 4] [-N 4]
            ggrab sync [ССЫЛКА] [-o ПАПКА] [-a] [--dry-run] [--archive-removed]
              sync                 Скачать недостающее и обновить ggrab.m3u8
              --archive-removed    Перенести выбывшие записи в .ggrab-archive

              -a, --audio          Извлечь MP3 из видео
              --single             Только текущий ролик YouTube со ссылкой на плейлист
              -o, --output ПАПКА   Куда сохранить файлы (по умолчанию downloads)
              -i, --input ФАЙЛ     Ссылки по одной на строку, - для стандартного ввода
              -j, --jobs N         Одновременные загрузки, от 1 до 8 (по умолчанию 4)
                  --threads N      То же, что --jobs
              -N, --fragments N    Фрагменты DASH/HLS на загрузку, 1–16 (по умолчанию 4)
              --dry-run            План загрузок без сети и записи на диск
              --sites              Список распознаваемых сервисов
              --gallery            Загрузить изображения через gallery-dl
              --list-tracks        Показать треки Яндекс Музыки без загрузки аудио
              -h, --help           Справка

            Для Spotify и Яндекс Музыки записи подбираются на YouTube.
            """;

    private static String readIntro() {
        try (var stream = Main.class.getResourceAsStream("/cliIntro.txt")) {
            if (stream == null) throw new IllegalStateException("Отсутствует cliIntro.txt");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void main(String[] args) {
        if (args.length == 0 && !GraphicsEnvironment.isHeadless()) {
            SwingUtilities.invokeLater(() -> new Window().show());
            return;
        }
        // Keep redirected output readable even when Windows uses a legacy code page.
        if (System.console() == null) {
            System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
            System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));
        }
        try {
            System.exit(cli(args));
        } catch (IllegalArgumentException ex) {
            System.err.println(ex.getMessage());
            System.exit(2);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            System.exit(130);
        }
    }

    static int cli(String... args) throws InterruptedException {
        System.out.println(INTRO);
        System.out.println();
        if (args.length == 0 || Arrays.asList(args).contains("-h") || Arrays.asList(args).contains("--help")) {
            System.out.print(HELP);
            return 0;
        }
        if (args.length == 1 && args[0].equals("--sites")) {
            SiteCatalog.print();
            return 0;
        }
        try {
            if (args[0].equals("sync")) return Sync.run(Arrays.copyOfRange(args, 1, args.length));
            return Batch.run(CliOptions.parse(args));
        } catch (IOException e) {
            System.err.println((args[0].equals("sync") ? "Ошибка синхронизации. " : "Ошибка чтения списка ссылок. ") + e.getMessage());
            return 1;
        }
    }
}
