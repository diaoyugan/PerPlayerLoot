package top.diaoyugan.perPlayerLoot.personal;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.diaoyugan.perPlayerLoot.PerPlayerLoot;
import top.diaoyugan.perPlayerLoot.storage.LootStorage;

class PersonalDropManagerTest {
    @Test
    void delayedJoinRequiresTheSameOnlineSession() {
        var plugin = mock(PerPlayerLoot.class);
        var storage = mock(LootStorage.class);
        var visibility = mock(PersonalEntityVisibilityAdapter.class);
        var manager = new PersonalDropManager(plugin, storage, visibility);
        var scheduler = mock(BukkitScheduler.class);
        var player = mock(Player.class);
        var join = mock(PlayerJoinEvent.class);
        UUID owner = UUID.randomUUID();
        when(join.getPlayer()).thenReturn(player);
        when(player.getUniqueId()).thenReturn(owner);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            manager.onPlayerJoin(join);
            var task = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTaskLater(eq(plugin), task.capture(), eq(20L));

            task.getValue().run();
            verifyNoInteractions(storage, visibility);

            when(player.isOnline()).thenReturn(true);
            Player replacement = mock(Player.class);
            bukkit.when(() -> Bukkit.getPlayer(owner)).thenReturn(replacement);
            task.getValue().run();
            verifyNoInteractions(storage, visibility);

            bukkit.when(() -> Bukkit.getPlayer(owner)).thenReturn(player);
            task.getValue().run();
            verify(storage).getDropsForOwner(owner, PersonalDropState.ACTIVE,
                PersonalDropState.PENDING, PersonalDropState.RECOVERED);
            verify(visibility).resendClaimedFrameViews(player);
        }
    }
}
