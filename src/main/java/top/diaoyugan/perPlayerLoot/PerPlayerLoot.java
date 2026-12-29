package top.diaoyugan.perPlayerLoot;

import java.util.List;
import java.util.logging.Level;
import org.bukkit.plugin.java.JavaPlugin;
import top.diaoyugan.perPlayerLoot.command.PerPlayerLootCommand;
import top.diaoyugan.perPlayerLoot.config.ConfigUpdater;
import top.diaoyugan.perPlayerLoot.config.PluginSettings;
import top.diaoyugan.perPlayerLoot.listener.LootListener;
import top.diaoyugan.perPlayerLoot.listener.BrushableLootListener;
import top.diaoyugan.perPlayerLoot.listener.ItemFrameLootListener;
import top.diaoyugan.perPlayerLoot.listener.MinecartLootListener;
import top.diaoyugan.perPlayerLoot.listener.ContainerProtectionListener;
import top.diaoyugan.perPlayerLoot.listener.ClaimChunkListener;
import top.diaoyugan.perPlayerLoot.listener.ClaimReadinessGuard;
import top.diaoyugan.perPlayerLoot.logging.AdvancedLogger;
import top.diaoyugan.perPlayerLoot.loot.LootGenerator;
import top.diaoyugan.perPlayerLoot.message.Messages;
import top.diaoyugan.perPlayerLoot.personal.PersonalDropManager;
import top.diaoyugan.perPlayerLoot.personal.PersonalEntityVisibilityAdapter;
import top.diaoyugan.perPlayerLoot.personal.PersonalEntityVisibilityAdapters;
import top.diaoyugan.perPlayerLoot.storage.LootStorage;

public final class PerPlayerLoot extends JavaPlugin {

    private LootStorage lootStorage;
    private LootListener lootListener;
    private PersonalEntityVisibilityAdapter visibilityAdapter;
    private PersonalDropManager personalDropManager;
    private AdvancedLogger advancedLogger;
    private volatile PluginSettings settings;
    private BrushableLootListener brushableLootListener;

    @Override
    public void onEnable() {
        LootGenerator generator = LootGenerator.initialize(getServer(), getLogger());
        reloadPluginConfiguration();
        this.advancedLogger = new AdvancedLogger(this);
        this.advancedLogger.reload();

        this.lootStorage = new LootStorage(this);
        this.lootStorage.load();

        ClaimReadinessGuard claimReadiness = new ClaimReadinessGuard(this.lootStorage);
        ClaimChunkListener claimChunks = new ClaimChunkListener(this.lootStorage);
        getServer().getPluginManager().registerEvents(claimReadiness, this);
        getServer().getPluginManager().registerEvents(claimChunks, this);

        this.visibilityAdapter = PersonalEntityVisibilityAdapters.create(this, this.lootStorage);
        this.personalDropManager = new PersonalDropManager(this, this.lootStorage, this.visibilityAdapter);
        this.personalDropManager.start();
        this.personalDropManager.restoreOnlinePlayerDrops();

        this.lootListener = new LootListener(
            this,
            this.lootStorage,
            generator
        );
        getServer().getPluginManager().registerEvents(
            lootListener,
            this
        );
        lootListener.tagLoadedLootContainers();
        getServer().getPluginManager().registerEvents(
            new ItemFrameLootListener(this, this.personalDropManager, this.lootStorage, claimReadiness),
            this
        );
        getServer().getPluginManager().registerEvents(
            new MinecartLootListener(this, this.lootStorage, lootListener),
            this
        );
        getServer().getPluginManager().registerEvents(new ContainerProtectionListener(lootListener), this);

        this.brushableLootListener = new BrushableLootListener(
            this,
            this.lootStorage,
            this.personalDropManager,
            claimReadiness,
            generator
        );
        getServer().getPluginManager().registerEvents(this.brushableLootListener, this);
        this.brushableLootListener.start();
        this.brushableLootListener.tagLoadedBrushables();
        claimChunks.loadAlreadyLoadedChunks();

        registerCommand(
            "perplayerloot",
            "Manage PerPlayerLoot and its database.",
            List.of("ppl"),
            new PerPlayerLootCommand(this, lootListener, this.lootStorage)
        );
    }

    @Override
    public void onDisable() {
        if (this.lootListener != null) shutdown("container inventories", this.lootListener::close);
        if (this.personalDropManager != null) {
            shutdown("personal drop maintenance", this.personalDropManager::close);
            shutdown("personal drops", this.personalDropManager::recoverAllActiveDrops);
        }
        if (this.brushableLootListener != null) shutdown("archaeology", this.brushableLootListener::close);
        if (this.visibilityAdapter != null) shutdown("entity visibility", this.visibilityAdapter::close);
        if (this.lootStorage != null) shutdown("loot storage", this.lootStorage::save);
        if (this.advancedLogger != null) shutdown("advanced logging", this.advancedLogger::close);
    }

    private void shutdown(final String component, final Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | LinkageError failure) {
            getLogger().log(Level.SEVERE, "Could not shut down " + component, failure);
        }
    }

    public void reloadPluginConfiguration() {
        ConfigUpdater.update(this);
        reloadConfig();
        this.settings = PluginSettings.from(getConfig());
        Messages.load(this);
        if (this.advancedLogger != null) {
            this.advancedLogger.reload();
        }
    }

    public void logAdvanced(final String format, final Object... arguments) {
        if (this.advancedLogger != null) {
            this.advancedLogger.log(format, arguments);
        }
    }

    public boolean isAdvancedLoggingEnabled() {
        return this.advancedLogger != null && this.advancedLogger.isEnabled();
    }

    public PluginSettings settings() {
        return this.settings;
    }
}
