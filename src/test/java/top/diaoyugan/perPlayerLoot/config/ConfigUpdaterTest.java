package top.diaoyugan.perPlayerLoot.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.diaoyugan.perPlayerLoot.PerPlayerLoot;

class ConfigUpdaterTest {
    @TempDir Path directory;

    @Test
    void malformedYamlIsLeftIntact() throws Exception {
        Path config = this.directory.resolve("config.yml");
        String original = "database:\n  password: \"unfinished";
        Files.writeString(config, original);
        var plugin = mock(PerPlayerLoot.class);
        when(plugin.getDataFolder()).thenReturn(this.directory.toFile());

        assertThrows(IllegalStateException.class, () -> ConfigUpdater.update(plugin));

        assertEquals(original, Files.readString(config));
    }
}
