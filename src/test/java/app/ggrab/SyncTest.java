package app.ggrab;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SyncTest {
    @Test
    void syncKeepsOrderAndOnlyArchivesPreviousMembers(@TempDir Path folder) throws Exception {
        var source = Media.parse("soundcloud.com/a/sets/b");
        var old = new Sync.State(source.url(), true, Set.of("1", "2", "3"));
        for (String id : List.of("1", "2", "3", "99"))
            Files.writeString(folder.resolve("song [" + id + "].mp3"), id);
        var a = new Sync.Entry("1", "A", 1, source);
        var b = new Sync.Entry("2", "B", 2, source);
        var options = new CliOptions(folder, true, false, false, 2, 4, false, false, List.of(source.url()));
        assertEquals(0, Sync.update(source, List.of(b,a,b), options, old, false));
        assertEquals(List.of("#EXTM3U","./song [2].mp3","./song [1].mp3","./song [2].mp3"),
                Files.readAllLines(folder.resolve(Sync.LIST)));
        assertTrue(Files.exists(folder.resolve("song [3].mp3")));
        assertEquals(0, Sync.update(source, List.of(b,a), options, old, true));
        assertTrue(Files.exists(folder.resolve(".ggrab-archive/song [3].mp3")));
        assertTrue(Files.exists(folder.resolve("song [99].mp3")));
        assertThrows(IllegalArgumentException.class, () -> Main.cli("sync", "youtu.be/other", "-o", folder.toString()));
    }

    @Test
    void emptySourceNeverArchives(@TempDir Path folder) throws Exception {
        var source = Media.parse("music.yandex.ru/album/42");
        var old = new Sync.State(source.url(), true, Set.of("YM-1"));
        var file = Files.writeString(folder.resolve("song [YM-1].mp3"), "one");
        var options = new CliOptions(folder, true, false, false, 2, 4, false, false, List.of(source.url()));
        assertThrows(java.io.IOException.class, () -> Sync.update(source, List.of(), options, old, true));
        assertTrue(Files.exists(file));
    }
}
