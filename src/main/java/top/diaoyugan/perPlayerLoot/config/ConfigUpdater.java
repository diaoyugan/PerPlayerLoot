package top.diaoyugan.perPlayerLoot.config;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import top.diaoyugan.perPlayerLoot.PerPlayerLoot;

public final class ConfigUpdater {

    private ConfigUpdater() {
    }

    public static void update(final PerPlayerLoot plugin) {
        File configFile = new File(plugin.getDataFolder(), "config.yml");
        if (!configFile.exists()) {
            plugin.saveResource("config.yml", false);
            return;
        }

        YamlConfiguration currentConfig = new YamlConfiguration();
        try {
            currentConfig.load(configFile);
        } catch (InvalidConfigurationException exception) {
            // YAML parser diagnostics may contain the password line.
            throw new IllegalStateException("Invalid YAML in config.yml. Correct the file before retrying.");
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read config.yml.", exception);
        }
        YamlConfiguration defaultConfig = loadDefaultConfig(plugin);
        YamlConfiguration updatedConfig = new YamlConfiguration();

        copyKnownKeys(defaultConfig, currentConfig, updatedConfig, "");
        Path target = configFile.toPath().toAbsolutePath();
        try {
            Path temporary = Files.createTempFile(target.getParent(), "config-", ".tmp");
            try {
                updatedConfig.save(temporary.toFile());
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException exception) {
            plugin.getLogger().log(Level.WARNING, "Could not update config.yml. Using the current file.", exception);
        }
    }

    private static YamlConfiguration loadDefaultConfig(final PerPlayerLoot plugin) {
        try (InputStream inputStream = plugin.getResource("config.yml")) {
            if (inputStream == null) throw new IOException("Bundled config.yml is missing.");
            YamlConfiguration defaults = new YamlConfiguration();
            defaults.load(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
            return defaults;
        } catch (IOException | InvalidConfigurationException exception) {
            throw new IllegalStateException("Could not read bundled config.yml.", exception);
        }
    }

    private static void copyKnownKeys(
        final ConfigurationSection defaults,
        final ConfigurationSection current,
        final ConfigurationSection target,
        final String parentPath
    ) {
        for (String key : defaults.getKeys(false)) {
            String path = parentPath.isEmpty() ? key : parentPath + "." + key;
            if (defaults.isConfigurationSection(key)) {
                ConfigurationSection child = target.createSection(key);
                copyComments(defaults, target, key);
                copyKnownKeys(
                    defaults.getConfigurationSection(key),
                    current == null ? null : current.getConfigurationSection(key),
                    child,
                    path
                );
                continue;
            }

            Object value = current != null && current.contains(key, true)
                ? current.get(key)
                : defaults.get(key);
            target.set(key, value);
            copyComments(defaults, target, key);
        }
    }

    private static void copyComments(
        final ConfigurationSection source,
        final ConfigurationSection target,
        final String key
    ) {
        target.setComments(key, source.getComments(key));
        target.setInlineComments(key, source.getInlineComments(key));
    }
}

