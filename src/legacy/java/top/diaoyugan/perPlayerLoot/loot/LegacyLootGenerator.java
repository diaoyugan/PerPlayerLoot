package top.diaoyugan.perPlayerLoot.loot;

import java.util.Collection;
import java.util.List;
import java.util.Random;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.loot.LootContext;
import org.bukkit.loot.LootTable;

public final class LegacyLootGenerator implements LootGenerator.Legacy {
    @Override
    @SuppressWarnings("unused")
    public void checkCompatibility(final World world) {
        // Resolve both overloads without generating loot or firing inventory events.
        interface Fill { void run(LootTable table, Inventory inventory, Random random, LootContext context); }
        interface Populate { Collection<ItemStack> run(LootTable table, Random random, LootContext context); }
        Fill fill = LootTable::fillInventory;
        Populate populate = LootTable::populateLoot;
        new LootContext.Builder(new Location(world, 0, 0, 0))
            .lootedEntity(null).killer(null).luck(0.0F).build();
    }

    private static LootContext.Builder context(final Player player, final Location origin) {
        // Legacy Paper uses the looted entity for THIS_ENTITY and overrides ORIGIN with its position.
        return new LootContext.Builder(origin).lootedEntity(player).luck(LootGenerator.luck(player));
    }

    @Override
    public void fillInventory(
        final LootTable table,
        final Inventory inventory,
        final Player player,
        final Location origin,
        final long seed
    ) {
        table.fillInventory(inventory, new Random(seed), context(player, origin).build());
    }

    @Override
    public List<ItemStack> brush(final LootTable table, final Player player, final Location origin, final long seed) {
        // Archaeology requires TOOL. Legacy Paper only supplies the active item when a killer is set.
        LootContext context = context(player, origin).killer(player).build();
        return LootGenerator.copyLoot(table.populateLoot(new Random(seed), context));
    }
}
