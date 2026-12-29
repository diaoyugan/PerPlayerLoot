package top.diaoyugan.perPlayerLoot.loot;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

class ModernStartupTest {
    private final Logger logger = mock(Logger.class);
    private final Server server = mock(Server.class);

    @Test
    void verifiedModernVersionLoadsWithoutWarning() {
        when(this.server.getMinecraftVersion()).thenReturn("26.4");
        assertInstanceOf(LootGenerator.Modern.class, LootGenerator.initialize(this.server, this.logger));
        verify(this.logger, never()).warning(anyString());
    }

    @Test
    void futureVersionsUseModernWhenTheApiIsCompatible() {
        when(this.server.getWorlds()).thenReturn(List.of(mock(World.class)));
        for (String version : List.of("26.4.1", "26.5", "26.10", "27.1", "28.2", "unknown")) {
            when(this.server.getMinecraftVersion()).thenReturn(version);
            assertInstanceOf(LootGenerator.Modern.class, LootGenerator.initialize(this.server, this.logger));
            verify(this.logger).warning(contains(version));
        }
    }
}
