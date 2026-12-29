package top.diaoyugan.perPlayerLoot.loot;

import io.papermc.paper.loot.LootContextKey;
import io.papermc.paper.loot.LootContextKeys;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.loot.LootContext;
import org.bukkit.loot.LootTable;

public final class ModernLootGenerator implements LootGenerator.Modern {
    @Override
    @SuppressWarnings("unused")
    public void checkCompatibility(final World world) {
        // Method references force linkage without rolling a data pack table or firing inventory events.
        interface Fill { void run(LootTable table, Inventory inventory, LootContext context); }
        Fill fill = LootTable::fillInventory;
        BiFunction<LootTable, LootContext, Collection<ItemStack>> populate = LootTable::populateLoot;
        Function<LootTable, Set<LootContextKey>> required = LootTable::requiredContextKeys;
        Function<LootTable, Set<LootContextKey>> allowed = LootTable::allowedContextKeys;
        BiPredicate<LootTable, LootContext> valid = LootTable::isValidContext;
        Function<Player, ItemStack> activeItem = Player::getActiveItem;

        LootContext context = LootContext.builder(world)
            .withRandom(new Random(0L))
            .luck(1.0F)
            .with(LootContextKeys.ORIGIN, new Location(world, 0, 0, 0))
            .build();
        if (!context.has(LootContextKeys.ORIGIN) || LootContextKeys.THIS_ENTITY == null
            || LootContextKeys.TOOL == null || context.getRandom() == null || context.getLuck() != 1.0F) {
            throw new IllegalStateException("Required loot context keys, random source or luck are unavailable.");
        }
    }

    @Override
    public void fillInventory(
        final LootTable table,
        final Inventory inventory,
        final Player player,
        final Location origin,
        final long seed
    ) {
        table.fillInventory(inventory, context(table, player, origin, seed, false));
    }

    @Override
    public List<ItemStack> brush(final LootTable table, final Player player, final Location origin, final long seed) {
        return LootGenerator.copyLoot(table.populateLoot(context(table, player, origin, seed, true)));
    }

    private static LootContext context(
        final LootTable table,
        final Player player,
        final Location origin,
        final long seed,
        final boolean archaeology
    ) {
        LootContext.Builder builder = LootContext.builder(origin.getWorld())
            .withRandom(new Random(seed))
            .luck(LootGenerator.luck(player));
        Set<LootContextKey> allowed = table.allowedContextKeys();
        if (allowed.contains(LootContextKeys.ORIGIN)) builder.with(LootContextKeys.ORIGIN, origin);
        if (allowed.contains(LootContextKeys.THIS_ENTITY)) builder.with(LootContextKeys.THIS_ENTITY, player);
        if (archaeology && allowed.contains(LootContextKeys.TOOL)) {
            ItemStack brush = player.getActiveItem();
            if (!brush.isEmpty()) builder.with(LootContextKeys.TOOL, brush);
        }

        LootContext context = builder.build();
        for (LootContextKey key : table.requiredContextKeys()) {
            if (!context.has(key)) {
                throw new IllegalArgumentException("Loot table " + table.getKey() + " requires " + key.key()
                    + " which is unavailable for " + (archaeology ? "archaeology" : "containers"));
            }
        }
        if (!table.isValidContext(context)) {
            throw new IllegalArgumentException("Loot table " + table.getKey()
                + " requires additional context unavailable through the public Paper API");
        }
        return context;
    }
}
