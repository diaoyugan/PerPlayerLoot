package top.diaoyugan.perPlayerLoot.listener;

import java.util.List;
import java.util.Random;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.loot.LootContext;
import org.bukkit.loot.LootTable;

final class PaperLootGenerator {
    private PaperLootGenerator() { }

    private static LootContext.Builder context(final Player player, final Location origin) {
        AttributeInstance luck = player.getAttribute(Attribute.LUCK);
        // Paper 26.2 uses the looted entity for THIS_ENTITY and overrides ORIGIN with its position.
        return new LootContext.Builder(origin)
            .lootedEntity(player)
            .luck(luck == null ? 0.0F : (float) luck.getValue());
    }

    static void fillInventory(
        final LootTable table,
        final Inventory inventory,
        final Player player,
        final Location origin,
        final long seed
    ) {
        table.fillInventory(inventory, new Random(seed), context(player, origin).build());
    }

    static List<ItemStack> brush(final LootTable table, final Player player, final Location origin, final long seed) {
        // Archaeology requires TOOL. Paper only supplies the active item when a killer is set.
        LootContext context = context(player, origin).killer(player).build();
        return table.populateLoot(new Random(seed), context).stream()
            .filter(item -> item != null && !item.getType().isAir())
            .map(ItemStack::clone)
            .toList();
    }
}
