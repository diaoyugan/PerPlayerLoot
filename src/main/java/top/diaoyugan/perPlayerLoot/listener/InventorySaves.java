package top.diaoyugan.perPlayerLoot.listener;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.inventory.ItemStack;
import top.diaoyugan.perPlayerLoot.storage.LootStorage;

/** Main-thread queue. Only the most recent snapshot of each open view may be retried. */
final class InventorySaves {
    private final LootStorage storage;
    private final Logger logger;
    private final Map<PerPlayerLootInventoryHolder, Save> pending = new HashMap<>();

    InventorySaves(final LootStorage storage, final Logger logger) {
        this.storage = storage;
        this.logger = logger;
    }

    boolean save(final PerPlayerLootInventoryHolder holder, final ItemStack[] contents) {
        if (holder.hasSameContents(contents)) return false;
        Map<String, ItemStack[]> parts = new LinkedHashMap<>();
        for (InventoryPart part : holder.parts()) {
            ItemStack[] items = new ItemStack[part.size()];
            for (int i = 0; i < items.length; i++) {
                ItemStack item = contents[part.offset() + i];
                if (item != null) items[i] = item.clone();
            }
            parts.put(part.containerKey(), items);
        }
        holder.rememberContents(contents);
        submit(holder, parts);
        return true;
    }

    private void submit(final PerPlayerLootInventoryHolder holder, final Map<String, ItemStack[]> parts) {
        CompletableFuture<Void> write;
        try {
            write = this.storage.setContainerInventoriesAsync(holder.playerId(), parts);
        } catch (RuntimeException | LinkageError failure) {
            write = CompletableFuture.failedFuture(failure);
        }
        this.pending.put(holder, new Save(parts, write));
        List<String> keys = List.copyOf(parts.keySet());
        write.whenComplete((ignored, failure) -> {
            if (failure != null) {
                this.logger.log(Level.SEVERE, "Failed to save loot for " + holder.playerId()
                    + " in " + keys + ". Retaining latest inventory for retry.", failure);
            }
        });
    }

    boolean blocksOpen(final UUID player, final String key) {
        return this.pending.entrySet().stream().anyMatch(entry ->
            entry.getKey().playerId().equals(player) && entry.getValue().parts.containsKey(key)
                && !entry.getValue().success());
    }

    void forget(final String key) {
        for (Save save : this.pending.values()) save.parts.remove(key);
        this.pending.values().removeIf(save -> save.parts.isEmpty());
    }

    void tick(final boolean retry) {
        this.pending.values().removeIf(Save::success);
        if (!retry || this.pending.isEmpty()) return;
        for (var holder : List.copyOf(this.pending.keySet())) {
            Save save = this.pending.get(holder);
            if (save.write.isCompletedExceptionally()) submit(holder, save.parts);
        }
    }

    void flush() {
        // The SQLite executor completes these futures without a main-thread callback.
        for (Save save : this.pending.values()) save.write.handle((result, failure) -> null).join();
        tick(true);
        for (var entry : this.pending.entrySet()) {
            Save save = entry.getValue();
            if (!save.write.handle((result, failure) -> failure == null).join()) {
                try {
                    this.storage.retainUnsavedInventories(entry.getKey().playerId(), save.parts);
                } catch (RuntimeException | LinkageError failure) {
                    this.logger.log(Level.SEVERE, "Could not preserve personal inventories " + save.parts.keySet(), failure);
                }
            }
        }
        tick(false);
    }

    private record Save(Map<String, ItemStack[]> parts, CompletableFuture<Void> write) {
        boolean success() {
            return write.isDone() && !write.isCompletedExceptionally();
        }
    }
}
