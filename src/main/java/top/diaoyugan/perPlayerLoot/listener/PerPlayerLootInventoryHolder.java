package top.diaoyugan.perPlayerLoot.listener;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

final class PerPlayerLootInventoryHolder implements InventoryHolder {

    private final UUID playerId;
    private final List<InventoryPart> parts;
    private ItemStack[] lastQueuedContents;

    PerPlayerLootInventoryHolder(
        final UUID playerId,
        final List<InventoryPart> parts
    ) {
        this.playerId = playerId;
        this.parts = List.copyOf(parts);
    }

    UUID playerId() {
        return this.playerId;
    }

    List<InventoryPart> parts() {
        return this.parts;
    }

    void rememberContents(final ItemStack[] contents) {
        this.lastQueuedContents = Arrays.stream(contents)
            .map(item -> item == null || item.isEmpty() ? null : item.clone())
            .toArray(ItemStack[]::new);
    }

    boolean hasSameContents(final ItemStack[] contents) {
        if (this.lastQueuedContents == null || contents.length != this.lastQueuedContents.length) return false;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            ItemStack normalized = item == null || item.isEmpty() ? null : item;
            if (!java.util.Objects.equals(this.lastQueuedContents[slot], normalized)) return false;
        }
        return true;
    }

    @Override
    public @NotNull Inventory getInventory() {
        throw new UnsupportedOperationException("Virtual holder does not own a fixed inventory.");
    }
}

