package app.ggrab;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.regex.Pattern;

final class Window {
    private static final Color ACCENT = new Color(0x086457);
    private static final Pattern PERCENT = Pattern.compile("^\\[download]\\s+([0-9.]+)%");
    private final JFrame frame = new JFrame("ggrab");
    private final JTextField url = new JTextField();
    private final JButton paste = new JButton("Вставить");
    private final JCheckBox audio = new JCheckBox("Только MP3");
    private final JCheckBox single = new JCheckBox("Только текущий ролик");
    private final JLabel info = new JLabel();
    private final JLabel location = new JLabel();
    private final JButton browse = new JButton("Изменить…");
    private final JButton action = new JButton("Скачать");
    private final JTextArea output = new JTextArea(9, 48);
    private final JProgressBar progress = new JProgressBar();
    private Path folder = Path.of("downloads").toAbsolutePath().normalize();
    private Media media;
    private Download active;

    void show() {
        var panel = new JPanel(new GridBagLayout());
        panel.setBackground(Color.WHITE);
        panel.setBorder(BorderFactory.createEmptyBorder(18, 24, 20, 24));
        var title = new JLabel("ggrab");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 30f));
        title.setForeground(ACCENT);
        var open = new JButton("Открыть папку");
        var controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        controls.setOpaque(false);
        audio.setOpaque(false);
        single.setOpaque(false);
        controls.add(audio);
        controls.add(Box.createHorizontalStrut(18));
        controls.add(single);
        for (var c : List.of(url, audio, single, open, paste, browse, location, info)) {
            c.setFont(new Font(Font.DIALOG, Font.PLAIN, 14));
        }
        url.setColumns(20);
        info.setForeground(ACCENT);
        location.setPreferredSize(new Dimension(200, 30));
        location.setToolTipText(folder.toString());
        url.setMargin(new Insets(6, 6, 6, 6));
        action.setFont(action.getFont().deriveFont(Font.BOLD, 15f));
        action.setBackground(ACCENT);
        action.setForeground(Color.WHITE);
        action.setBorder(BorderFactory.createEmptyBorder(11, 12, 11, 12));
        output.setBackground(new Color(0xF5F7F9));
        output.setForeground(new Color(0x354459));
        output.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        output.setEditable(false);
        output.setLineWrap(true);
        output.setWrapStyleWord(true);
        output.setMargin(new Insets(8, 8, 8, 8));
        progress.setPreferredSize(new Dimension(0, 5));
        progress.setForeground(ACCENT);
        progress.setBorderPainted(false);
        addRow(panel, 0, title, open);
        addRow(panel, 1, new JLabel("Ссылка на трек, видео или плейлист"), null);
        addRow(panel, 2, url, paste);
        addRow(panel, 3, info, null);
        addRow(panel, 4, controls, null);
        addRow(panel, 5, location, browse);
        addRow(panel, 6, action, null);
        addRow(panel, 7, progress, null);
        var scroll = new JScrollPane(output);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        addRow(panel, 8, scroll, null);
        location.setText(folder.toString());

        url.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { preview(); }
            public void removeUpdate(DocumentEvent e) { preview(); }
            public void changedUpdate(DocumentEvent e) { preview(); }
        });
        paste.addActionListener(e -> { url.selectAll(); url.paste(); });
        audio.addActionListener(e -> preview());
        browse.addActionListener(e -> {
            var chooser = new JFileChooser(folder.toFile());
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
                folder = chooser.getSelectedFile().toPath();
                location.setText(folder.toString());
                location.setToolTipText(folder.toString());
            }
        });
        open.addActionListener(e -> {
            try {
                Desktop.getDesktop().open(Files.createDirectories(folder).toFile());
            } catch (IOException | UnsupportedOperationException ex) {
                output.setText("Не удалось открыть папку. " + ex.getMessage());
            }
        });
        action.addActionListener(e -> {
            if (active == null) start();
            else {
                action.setEnabled(false);
                action.setText("Остановка…");
                active.cancel();
            }
        });
        UIManager.put("Button.disabledText", new Color(0x465269));
        frame.addWindowListener(new WindowAdapter() {
            public void windowClosing(WindowEvent e) {
                if (active != null) active.cancel();
            }
        });
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setContentPane(panel);
        frame.getRootPane().setDefaultButton(action);
        frame.setMinimumSize(new Dimension(560, 495));
        frame.setSize(680, 555);
        frame.setLocationRelativeTo(null);
        preview();
        frame.setVisible(true);
        url.requestFocusInWindow();
    }

    private static void addRow(JPanel panel, int row, JComponent main, JButton right) {
        var c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = row;
        c.fill = GridBagConstraints.BOTH;
        c.weightx = 1;
        c.weighty = main instanceof JScrollPane ? 1 : 0;
        c.gridwidth = right == null ? 2 : 1;
        c.insets = new Insets(5, 0, 5, 0);
        panel.add(main, c);
        if (right != null) {
            c.gridx = 1;
            c.weightx = 0;
            c.insets.left = 10;
            panel.add(right, c);
        }
    }

    private void preview() {
        try {
            media = Media.parse(url.getText());
            info.setText(media.description(media.service() != Media.Service.GALLERY && audio.isSelected()));
        } catch (IllegalArgumentException ex) {
            media = null;
            info.setText(url.getText().isBlank() ? "YouTube, Яндекс Музыка, VK, Spotify, TikTok и другие" : ex.getMessage());
        }
        updateControls();
    }

    private void updateControls() {
        action.setEnabled(media != null);
        action.setBackground(media == null ? new Color(0xE2E9ED) : ACCENT);
        audio.setVisible(media == null || (!media.audio(false) && media.service() != Media.Service.GALLERY));
        single.setVisible(media != null && media.youtube());
        controlsEnabled(true);
    }

    private void controlsEnabled(boolean enabled) {
        for (var c : List.of(url, paste, audio, single, browse)) c.setEnabled(enabled);
        frame.getRootPane().setDefaultButton(enabled ? action : null);
    }

    private void start() {
        var job = new Download();
        active = job;
        var source = media;
        var destination = folder;
        boolean mp3 = audio.isVisible() && audio.isSelected();
        boolean onlyVideo = single.isVisible() && single.isSelected();
        controlsEnabled(false);
        action.setText("Остановить");
        action.setBackground(new Color(0x993926));
        progress.setIndeterminate(true);
        output.setText(Main.INTRO + "\n\n");
        new SwingWorker<Boolean, String>() {
            protected Boolean doInBackground() throws Exception {
                return job.run(source, destination, mp3, onlyVideo, this::publish);
            }

            protected void process(List<String> lines) {
                var match = PERCENT.matcher(lines.get(lines.size() - 1));
                if (match.find()) {
                    progress.setIndeterminate(false);
                    progress.setValue((int) Double.parseDouble(match.group(1)));
                } else {
                    progress.setIndeterminate(true);
                }
                output.append(String.join("\n", lines) + "\n");
                int length = output.getDocument().getLength();
                if (length > 80000) output.replaceRange("", 0, length - 60000);
                output.setCaretPosition(output.getDocument().getLength());
            }

            protected void done() {
                boolean stopped = !action.isEnabled();
                try {
                    info.setText(get() ? "Загрузка завершена" : "Проверьте журнал загрузки");
                } catch (ExecutionException ex) {
                    info.setText("Ошибка загрузки");
                    if (!stopped) output.append(ex.getCause().getMessage() + "\n");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                if (stopped) info.setText("Загрузка остановлена");
                active = null;
                progress.setIndeterminate(false);
                progress.setValue(0);
                action.setText("Скачать");
                updateControls();
                url.requestFocusInWindow();
                url.selectAll();
            }
        }.execute();
    }
}
