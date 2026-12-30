package top.diaoyugan.perPlayerLoot.listener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import top.diaoyugan.perPlayerLoot.storage.LootStorage;

class InventorySavesTest {
    private final UUID owner = UUID.randomUUID();
    private final LootStorage storage = mock(LootStorage.class);
    private final PerPlayerLootInventoryHolder holder = new PerPlayerLootInventoryHolder(this.owner, List.of(
        new InventoryPart("left", null, 0, 1),
        new InventoryPart("right", null, 1, 1)
    ));

    private InventorySaves queue() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setLevel(Level.OFF);
        return new InventorySaves(this.storage, logger);
    }

    @Test
    void blocksBothHalvesUntilLatestClonedSnapshotIsRetried() {
        InventorySaves saves = queue();
        ItemStack original = mock(ItemStack.class);
        ItemStack copy = mock(ItemStack.class);
        when(original.clone()).thenReturn(copy);
        CompletableFuture<Void> first = new CompletableFuture<>();
        when(this.storage.setContainerInventoriesAsync(eq(this.owner), anyMap()))
            .thenReturn(first)
            .thenReturn(CompletableFuture.failedFuture(new IllegalStateException()))
            .thenAnswer(call -> {
                Map<String, ItemStack[]> retry = call.getArgument(1);
                assertEquals(2, retry.size());
                assertSame(copy, retry.get("right")[0]);
                return CompletableFuture.completedFuture(null);
            });

        saves.save(this.holder, new ItemStack[] {original, null});
        saves.save(this.holder, new ItemStack[] {null, original});
        first.complete(null);
        saves.tick(false);
        assertTrue(saves.blocksOpen(this.owner, "left"));
        assertTrue(saves.blocksOpen(this.owner, "right"));
        assertFalse(saves.blocksOpen(UUID.randomUUID(), "left"));
        saves.tick(true);
        assertFalse(saves.blocksOpen(this.owner, "right"));
        saves.tick(true);
        verify(this.storage, times(3)).setContainerInventoriesAsync(eq(this.owner), anyMap());
    }

    @Test
    void linkageErrorsKeepLatestInventoryBlockedUntilRetrySucceeds() {
        InventorySaves saves = queue();
        ItemStack item = mock(ItemStack.class);
        when(item.clone()).thenReturn(item);
        CompletableFuture<Void> previous = new CompletableFuture<>();
        when(this.storage.setContainerInventoriesAsync(eq(this.owner), anyMap()))
            .thenReturn(previous)
            .thenThrow(new NoSuchMethodError("serializeItemsAsBytes"))
            .thenThrow(new NoSuchMethodError("serializeItemsAsBytes"))
            .thenAnswer(call -> {
                Map<String, ItemStack[]> retry = call.getArgument(1);
                assertNull(retry.get("left")[0]);
                assertSame(item, retry.get("right")[0]);
                return CompletableFuture.completedFuture(null);
            });

        saves.save(this.holder, new ItemStack[] {item, null});
        assertTrue(saves.save(this.holder, new ItemStack[] {null, item}));
        previous.complete(null);
        saves.tick(false);
        assertFalse(saves.save(this.holder, new ItemStack[] {null, item}));
        assertTrue(saves.blocksOpen(this.owner, "left"));
        assertTrue(saves.blocksOpen(this.owner, "right"));

        saves.tick(true);
        assertTrue(saves.blocksOpen(this.owner, "left"));
        assertTrue(saves.blocksOpen(this.owner, "right"));
        saves.tick(true);
        assertFalse(saves.blocksOpen(this.owner, "left"));
        assertFalse(saves.blocksOpen(this.owner, "right"));
        verify(this.storage, times(4)).setContainerInventoriesAsync(eq(this.owner), anyMap());
    }

    @Test
    void shutdownStagesInventoryWhenRetryThrowsLinkageError() {
        InventorySaves saves = queue();
        when(this.storage.setContainerInventoriesAsync(eq(this.owner), anyMap()))
            .thenReturn(CompletableFuture.failedFuture(new IllegalStateException()))
            .thenThrow(new NoSuchMethodError("serializeItemsAsBytes"));
        saves.save(this.holder, new ItemStack[2]);

        saves.flush();

        verify(this.storage, times(2)).setContainerInventoriesAsync(eq(this.owner), anyMap());
        verify(this.storage).retainUnsavedInventories(eq(this.owner), anyMap());
    }

    @Test
    void linkageErrorDuringShutdownRecoveryDoesNotSkipOtherInventories() {
        InventorySaves saves = queue();
        UUID other = UUID.randomUUID();
        var otherHolder = new PerPlayerLootInventoryHolder(other, this.holder.parts());
        when(this.storage.setContainerInventoriesAsync(any(UUID.class), anyMap()))
            .thenReturn(CompletableFuture.failedFuture(new IllegalStateException()));
        doThrow(new NoClassDefFoundError("ItemCodec")).doNothing()
            .when(this.storage).retainUnsavedInventories(any(UUID.class), anyMap());
        saves.save(this.holder, new ItemStack[2]);
        saves.save(otherHolder, new ItemStack[2]);

        saves.flush();

        verify(this.storage).retainUnsavedInventories(eq(this.owner), anyMap());
        verify(this.storage).retainUnsavedInventories(eq(other), anyMap());
        assertTrue(saves.blocksOpen(this.owner, "left"));
        assertTrue(saves.blocksOpen(other, "left"));
    }

    @Test
    void shutdownRetriesOnlyTheSurvivingHalf() {
        InventorySaves saves = queue();
        when(this.storage.setContainerInventoriesAsync(eq(this.owner), anyMap()))
            .thenThrow(new IllegalStateException())
            .thenAnswer(call -> {
                Map<String, ItemStack[]> retry = call.getArgument(1);
                assertFalse(retry.containsKey("left"));
                assertTrue(retry.containsKey("right"));
                return CompletableFuture.completedFuture(null);
            });
        saves.save(this.holder, new ItemStack[2]);
        saves.forget("left");
        saves.flush();
        verify(this.storage, times(2)).setContainerInventoriesAsync(eq(this.owner), anyMap());
        assertFalse(saves.blocksOpen(this.owner, "right"));
    }

    @Test
    void unchangedContentsDoNotSubmitAnotherWrite() {
        InventorySaves saves = queue();
        when(this.storage.setContainerInventoriesAsync(eq(this.owner), anyMap()))
            .thenReturn(CompletableFuture.completedFuture(null));
        this.holder.rememberContents(new ItemStack[2]);
        saves.save(this.holder, new ItemStack[2]);

        ItemStack changed = mock(ItemStack.class);
        when(changed.clone()).thenReturn(changed);
        saves.save(this.holder, new ItemStack[] {changed, null});
        saves.tick(false);
        saves.save(this.holder, new ItemStack[] {changed, null});

        verify(this.storage, times(1)).setContainerInventoriesAsync(eq(this.owner), anyMap());
    }

    @Test
    void shutdownStagesSnapshotsThatStillFailAfterRetry() {
        InventorySaves saves = queue();
        when(this.storage.setContainerInventoriesAsync(eq(this.owner), anyMap()))
            .thenReturn(CompletableFuture.failedFuture(new IllegalStateException()));
        saves.save(this.holder, new ItemStack[2]);

        saves.flush();

        verify(this.storage, times(2)).setContainerInventoriesAsync(eq(this.owner), anyMap());
        verify(this.storage).retainUnsavedInventories(eq(this.owner), anyMap());
    }
}
