package top.diaoyugan.perPlayerLoot.loot;

import java.util.Collection;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.loot.LootTable;

public interface LootGenerator {
    // Separate service descriptors keep the other generation out of provider discovery.
    interface Legacy extends LootGenerator { }
    interface Modern extends LootGenerator { }

    static LootGenerator initialize(final Server server, final Logger logger) {
        String version = server.getMinecraftVersion();
        Class<? extends LootGenerator> service = adapterFor(version);
        boolean verified = version.equals("26.2") || version.equals("26.3") || version.equals("26.4");
        if (!verified) {
            logger.warning("Paper " + version + " has not been verified. Checking the "
                + service.getSimpleName() + " loot API before enabling PerPlayerLoot.");
        }
        try {
            LootGenerator generator = ServiceLoader.load(service, LootGenerator.class.getClassLoader()).findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing loot adapter for Paper " + version));
            if (!verified) generator.checkCompatibility(server.getWorlds().getFirst());
            logger.info("Using " + generator.getClass().getSimpleName() + " for Paper " + version);
            return generator;
        } catch (LinkageError | ServiceConfigurationError | RuntimeException failure) {
            throw new IllegalStateException("Could not initialize the " + service.getSimpleName()
                + " loot API on Paper " + version + ". PerPlayerLoot cannot start.", failure);
        }
    }

    static Class<? extends LootGenerator> adapterFor(final String version) {
        Matcher parts = Pattern.compile("^(\\d+)\\.(\\d+)(?=[.\\-+]|$)").matcher(version);
        // A nonstandard version label can still provide the current API.
        if (!parts.find()) return Modern.class;
        int major = Integer.parseInt(parts.group(1));
        int minor = Integer.parseInt(parts.group(2));
        if (major < 26 || (major == 26 && minor < 2)) {
            throw new IllegalStateException("Paper " + version + " is below the minimum version 26.2.");
        }
        return major == 26 && minor < 4 ? Legacy.class : Modern.class;
    }

    void checkCompatibility(World world);

    void fillInventory(LootTable table, Inventory inventory, Player player, Location origin, long seed);

    List<ItemStack> brush(LootTable table, Player player, Location origin, long seed);

    static float luck(final Player player) {
        AttributeInstance luck = player.getAttribute(Attribute.LUCK);
        return luck == null ? 0.0F : (float) luck.getValue();
    }

    static List<ItemStack> copyLoot(final Collection<ItemStack> items) {
        return items.stream()
            .filter(item -> item != null && !item.getType().isAir())
            .map(ItemStack::clone)
            .toList();
    }
}
