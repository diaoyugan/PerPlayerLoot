package top.diaoyugan.perPlayerLoot.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import top.diaoyugan.perPlayerLoot.PerPlayerLoot;
import top.diaoyugan.perPlayerLoot.listener.LootListener;
import top.diaoyugan.perPlayerLoot.storage.LootStorage;

class PerPlayerLootCommandTest {
    private final LootStorage storage = mock(LootStorage.class);
    private final PerPlayerLootCommand command =
        new PerPlayerLootCommand(mock(PerPlayerLoot.class), mock(LootListener.class), this.storage);

    @Test
    void localConsoleCanExportAndOnlyOneExportCanRunAtATime() {
        var source = mock(CommandSourceStack.class);
        when(source.getSender()).thenReturn(mock(ConsoleCommandSender.class));
        when(this.storage.exportPlaintext()).thenReturn(new CompletableFuture<Path>());

        assertEquals(List.of("decrypt"), this.command.suggest(source, new String[] {"dec"}));
        this.command.execute(source, new String[] {"decrypt"});
        this.command.execute(source, new String[] {"decrypt"});

        verify(this.storage).exportPlaintext();
    }

    @Test
    void operatorsCommandBlocksRemoteConsoleAndEntityExecutorsCannotExport() {
        for (CommandSender sender : List.of(mock(Player.class), mock(BlockCommandSender.class),
            mock(RemoteConsoleCommandSender.class))) {
            var source = mock(CommandSourceStack.class);
            when(sender.hasPermission("perplayerloot.admin")).thenReturn(true);
            when(source.getSender()).thenReturn(sender);

            assertTrue(this.command.suggest(source, new String[] {"dec"}).isEmpty());
            this.command.execute(source, new String[] {"decrypt"});
        }

        var delegated = mock(CommandSourceStack.class);
        when(delegated.getSender()).thenReturn(mock(ConsoleCommandSender.class));
        when(delegated.getExecutor()).thenReturn(mock(Player.class));
        this.command.execute(delegated, new String[] {"decrypt"});

        verifyNoInteractions(this.storage);
    }
}
