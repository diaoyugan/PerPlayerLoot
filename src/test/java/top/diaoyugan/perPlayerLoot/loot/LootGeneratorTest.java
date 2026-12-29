package top.diaoyugan.perPlayerLoot.loot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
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

class LootGeneratorTest {
    private final Logger logger = mock(Logger.class);
    private final Server server = mock(Server.class);

    @Test
    void verifiedLegacyVersionsLoadWithoutWarnings() {
        for (String version : List.of("26.2", "26.3")) {
            when(this.server.getMinecraftVersion()).thenReturn(version);
            assertInstanceOf(LootGenerator.Legacy.class, LootGenerator.initialize(this.server, this.logger));
        }
        verify(this.logger, never()).warning(anyString());
    }

    @Test
    void comparesNumericComponentsAcrossYearBoundaries() {
        for (String version : List.of("26.2.1", "26.3.12", "26.3.99")) {
            assertEquals(LootGenerator.Legacy.class, LootGenerator.adapterFor(version), version);
        }
        for (String version : List.of("26.4.1", "26.5", "26.10", "26.40", "27.1", "27.1.2", "30.0", "27.1-pre1")) {
            assertEquals(LootGenerator.Modern.class, LootGenerator.adapterFor(version), version);
        }
    }

    @Test
    void olderVersionsStayBelowTheMinimum() {
        for (String version : List.of("1.21.11", "25.12", "26.1.99")) {
            var failure = assertThrows(IllegalStateException.class, () -> LootGenerator.adapterFor(version));
            assertTrue(failure.getMessage().contains(version));
        }
    }

    @Test
    void untestedLegacyPatchWarnsAndChecksTheAvailableApi() {
        when(this.server.getMinecraftVersion()).thenReturn("26.3.1");
        when(this.server.getWorlds()).thenReturn(List.of(mock(World.class)));
        assertInstanceOf(LootGenerator.Legacy.class, LootGenerator.initialize(this.server, this.logger));
        verify(this.logger).warning(contains("26.3.1"));
    }

    @Test
    void aFutureVersionWithOnlyThe26_2ApiFailsDuringInitialization() {
        when(this.server.getMinecraftVersion()).thenReturn("27.1");
        when(this.server.getWorlds()).thenReturn(List.of(mock(World.class)));
        var failure = assertThrows(IllegalStateException.class, () -> LootGenerator.initialize(this.server, this.logger));
        verify(this.logger).warning(contains("27.1"));
        assertTrue(failure.getMessage().contains("Modern"));
        assertInstanceOf(LinkageError.class, failure.getCause());
    }
}
