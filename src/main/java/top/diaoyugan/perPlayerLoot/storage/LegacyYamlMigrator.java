package top.diaoyugan.perPlayerLoot.storage;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import top.diaoyugan.perPlayerLoot.PerPlayerLoot;
import top.diaoyugan.perPlayerLoot.personal.PersonalDrop;
import top.diaoyugan.perPlayerLoot.personal.PersonalDropState;
import top.diaoyugan.perPlayerLoot.storage.LootStorage.StoredPersonalDrop;

/** One-time migration from the legacy YAML persistence format. */
final class LegacyYamlMigrator {
    private final PerPlayerLoot plugin;
    private final LootStorage storage;

    LegacyYamlMigrator(final PerPlayerLoot plugin, final LootStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
    }

    void migrateIfNeeded() {
        File source = new File(this.plugin.getDataFolder(), "loot-data.yml");
        File marker = new File(this.plugin.getDataFolder(), "loot-data.yml.migrated");
        if (!source.exists() || marker.exists()) return;
        if (this.storage.hasAnyData()) {
            this.plugin.getLogger().warning(
                "Both loot-data.yml and populated SQLite storage exist. Check whether legacy migration completed."
            );
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(source);
        } catch (IOException | InvalidConfigurationException exception) {
            throw new IllegalStateException("Could not read legacy loot-data.yml.", exception);
        }
        this.storage.importLegacyData(readContainers(yaml), readFrameClaims(yaml), readPersonalDrops(yaml));
        if (!source.renameTo(marker)) {
            this.plugin.getLogger().warning("Migrated loot-data.yml to SQLite, but could not rename the old file.");
        }
    }

    private Map<UUID, Map<String, byte[]>> readContainers(final FileConfiguration yaml) {
        Map<UUID, Map<String, byte[]>> inventories = new HashMap<>();
        if (!yaml.isConfigurationSection("containers")) return inventories;
        for (String escapedKey : yaml.getConfigurationSection("containers").getKeys(false)) {
            String key = escapedKey.replace("%2E", ".");
            String path = "containers." + escapedKey;
            if (!yaml.isConfigurationSection(path)) continue;
            for (String playerId : yaml.getConfigurationSection(path).getKeys(false)) {
                List<?> storedItems = yaml.getList(path + "." + playerId + ".contents", List.of());
                ItemStack[] contents = new ItemStack[storedItems.size()];
                for (int slot = 0; slot < storedItems.size(); slot++) {
                    if (storedItems.get(slot) instanceof ItemStack item) contents[slot] = item;
                }
                inventories.computeIfAbsent(UUID.fromString(playerId), ignored -> new HashMap<>())
                    .put(key, ItemStackCodec.serializeItems(contents));
            }
        }
        return inventories;
    }

    private Map<UUID, List<UUID>> readFrameClaims(final FileConfiguration yaml) {
        Map<UUID, List<UUID>> claims = new HashMap<>();
        if (!yaml.isConfigurationSection("frames")) return claims;
        for (String frameId : yaml.getConfigurationSection("frames").getKeys(false)) {
            String claimedPath = "frames." + frameId + ".claimed";
            if (!yaml.isConfigurationSection(claimedPath)) continue;
            for (String playerId : yaml.getConfigurationSection(claimedPath).getKeys(false)) {
                if (yaml.getBoolean(claimedPath + "." + playerId, false)) {
                    claims.computeIfAbsent(UUID.fromString(frameId), ignored -> new ArrayList<>())
                        .add(UUID.fromString(playerId));
                }
            }
        }
        return claims;
    }

    private List<StoredPersonalDrop> readPersonalDrops(final FileConfiguration yaml) {
        List<StoredPersonalDrop> drops = new ArrayList<>();
        if (!yaml.isConfigurationSection("drops")) return drops;
        for (String dropId : yaml.getConfigurationSection("drops").getKeys(false)) {
            String path = "drops." + dropId;
            ItemStack item = yaml.getItemStack(path + ".item");
            String loc = path + ".location";
            String worldId = yaml.getString(loc + ".world");
            if (item == null || worldId == null) {
                throw new IllegalStateException("Missing item or world for legacy personal drop " + dropId);
            }
            Location location = new Location(
                null, yaml.getDouble(loc + ".x"), yaml.getDouble(loc + ".y"), yaml.getDouble(loc + ".z"),
                (float) yaml.getDouble(loc + ".yaw"), (float) yaml.getDouble(loc + ".pitch")
            );
            PersonalDrop drop = new PersonalDrop(
                UUID.fromString(dropId),
                UUID.fromString(yaml.getString(path + ".owner")),
                UUID.fromString(yaml.getString(path + ".source")),
                item,
                location,
                UUID.fromString(worldId),
                yaml.getLong(path + ".created"),
                PersonalDropState.valueOf(yaml.getString(path + ".state", "RECOVERED"))
            );
            drops.add(StoredPersonalDrop.from(drop));
        }
        return drops;
    }
}
