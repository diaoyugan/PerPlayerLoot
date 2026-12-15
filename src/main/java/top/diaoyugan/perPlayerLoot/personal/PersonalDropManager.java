package top.diaoyugan.perPlayerLoot.personal;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BrushableBlock;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import top.diaoyugan.perPlayerLoot.PerPlayerLoot;
import top.diaoyugan.perPlayerLoot.message.Messages;
import top.diaoyugan.perPlayerLoot.logging.LogDescriptions;
import top.diaoyugan.perPlayerLoot.storage.ChunkKey;
import top.diaoyugan.perPlayerLoot.storage.LootStorage;

public final class PersonalDropManager implements Listener {

    private final PerPlayerLoot plugin;
    private final LootStorage storage;
    private final PersonalEntityVisibilityAdapter visibilityAdapter;
    private final Map<UUID, PersonalDrop> activeDrops = new HashMap<>();
    private final Map<UUID, Item> pendingPickups = new HashMap<>();
    private final Map<UUID, DropWrite> pendingWrites = new HashMap<>();
    private final Map<UUID, Map<UUID, PersonalDrop>> waitingForChunk = new HashMap<>();
    private Set<UUID> legacyDropIds = Set.of();
    private BukkitTask timeoutTask;

    public PersonalDropManager(
        final PerPlayerLoot plugin,
        final LootStorage storage,
        final PersonalEntityVisibilityAdapter visibilityAdapter
    ) {
        this.plugin = plugin;
        this.storage = storage;
        this.visibilityAdapter = visibilityAdapter;
    }

    /** Starts event handling and timeout maintenance after construction is complete. */
    public void start() {
        if (this.timeoutTask != null) {
            return;
        }
        this.legacyDropIds = this.storage.legacyDropIds();
        for (UUID id : this.legacyDropIds) {
            Item old = findItem(id);
            if (old != null) old.remove();
        }
        Bukkit.getPluginManager().registerEvents(this, this.plugin);
        this.timeoutTask = Bukkit.getScheduler().runTaskTimer(
            this.plugin,
            this::expireTimedOutDrops,
            20L * 30L,
            20L * 30L
        );
    }

    public void close() {
        if (this.timeoutTask != null) {
            this.timeoutTask.cancel();
            this.timeoutTask = null;
        }
    }

    public boolean isEnabled() {
        return this.visibilityAdapter != null;
    }

    public boolean sendBrushablePreview(
        final Player player,
        final Location location,
        final BrushableBlock brushable,
        final BlockFace brushFace
    ) {
        return this.visibilityAdapter != null
            && this.visibilityAdapter.sendBrushablePreview(player, location, brushable, brushFace);
    }

    public boolean createDrop(final Player player, final ItemFrame itemFrame) {
        if (!isEnabled()) {
            Messages.send(player, Messages.PERSONAL_DROPS_DISABLED);
            this.plugin.logAdvanced(
                "Could not create item-frame personal drop because ProtocolLib support is unavailable: player=%s, frameUuid=%s, location=%s",
                LogDescriptions.player(player),
                itemFrame.getUniqueId(),
                LogDescriptions.location(itemFrame.getLocation())
            );
            return false;
        }

        UUID sourceId = itemFrame.getUniqueId();
        UUID playerId = player.getUniqueId();
        if (this.storage.hasClaimedFrame(itemFrame, playerId) || hasActiveDrop(playerId, sourceId)) {
            Messages.send(player, Messages.FRAME_ALREADY_CLAIMED);
            this.visibilityAdapter.sendEmptyItemFrameToOwner(itemFrame, player);
            this.plugin.logAdvanced(
                "Rejected duplicate item-frame claim: player=%s, frameUuid=%s, location=%s",
                LogDescriptions.player(player),
                itemFrame.getUniqueId(),
                LogDescriptions.location(itemFrame.getLocation())
            );
            return false;
        }

        ItemStack loot = itemFrame.getItem().clone();
        if (loot.getType().isAir()) {
            return false;
        }

        Location spawnLocation = dropLocation(itemFrame);
        PersonalDrop pendingDrop = pendingDrop(player, sourceId, loot, spawnLocation);
        if (!this.storage.claimFrameWithDrop(itemFrame, playerId, pendingDrop)) {
            Messages.send(player, Messages.FRAME_ALREADY_CLAIMED);
            return false;
        }
        try {
            spawnAndLog(
                player,
                pendingDrop,
                dropVelocity(spawnLocation.getDirection()),
                "ITEM_FRAME entityUuid=" + itemFrame.getUniqueId()
            );
        } catch (RuntimeException exception) {
            this.plugin.getLogger().log(
                java.util.logging.Level.SEVERE,
                "Could not spawn a personal item-frame drop; it remains recoverable in storage.",
                exception
            );
        }
        this.visibilityAdapter.sendEmptyItemFrameToOwner(itemFrame, player);
        player.playSound(itemFrame.getLocation(), Sound.ENTITY_ITEM_FRAME_REMOVE_ITEM, 1.0F, 1.0F);
        return true;
    }

    public boolean createDrop(
        final Player player,
        final UUID sourceId,
        final ItemStack loot,
        final Location spawnLocation,
        final Vector velocity,
        final String sourceDescription
    ) {
        if (!isEnabled() || loot.getType().isAir()) {
            return false;
        }

        PersonalDrop storedDrop = pendingDrop(player, sourceId, loot, spawnLocation);
        this.storage.savePersonalDrop(storedDrop);
        spawnAndLog(player, storedDrop, velocity, sourceDescription);
        return true;
    }

    public boolean createBrushableDrops(
        final Player player,
        final String blockKey,
        final UUID sourceId,
        final List<ItemStack> loot,
        final Location spawnLocation,
        final Vector velocity,
        final String sourceDescription
    ) {
        List<PersonalDrop> pendingDrops = loot.stream()
            .filter(item -> item != null && !item.getType().isAir())
            .map(item -> pendingDrop(player, sourceId, item, spawnLocation))
            .toList();
        if (!isEnabled() || pendingDrops.isEmpty()) {
            return false;
        }
        if (!this.storage.claimBrushableWithDrops(blockKey, player.getUniqueId(), pendingDrops)) {
            return false;
        }
        for (PersonalDrop pendingDrop : pendingDrops) {
            try {
                spawnAndLog(player, pendingDrop, velocity, sourceDescription);
            } catch (RuntimeException exception) {
                this.plugin.getLogger().log(
                    java.util.logging.Level.SEVERE,
                    "Could not spawn a personal archaeology drop; it remains recoverable in storage.",
                    exception
                );
            }
        }
        return true;
    }

    private void spawnAndLog(
        final Player player,
        final PersonalDrop storedDrop,
        final Vector velocity,
        final String sourceDescription
    ) {
        PersonalDrop activeDrop = spawnDrop(storedDrop, player, velocity);
        this.plugin.logAdvanced(
            "Created personal item drop: player=%s, source=%s, sourceUuid=%s, dropEntityUuid=%s, location=%s, item=%s",
            LogDescriptions.player(player),
            sourceDescription,
            storedDrop.lootSourceId(),
            activeDrop.entityId(),
            LogDescriptions.location(storedDrop.spawnLocation()),
            LogDescriptions.item(storedDrop.itemStack())
        );
    }

    public boolean hasClaimedOrActiveDrop(final Player player, final ItemFrame itemFrame) {
        UUID sourceId = itemFrame.getUniqueId();
        UUID playerId = player.getUniqueId();
        return this.storage.hasClaimedFrame(itemFrame, playerId) || hasActiveDrop(playerId, sourceId);
    }

    public void restoreOnlinePlayerDrops() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            restoreDrops(player);
            if (this.visibilityAdapter != null) {
                this.visibilityAdapter.resendClaimedFrameViews(player);
            }
        }
    }

    public void recoverAllActiveDrops() {
        try {
            for (PersonalDrop drop : List.copyOf(this.activeDrops.values())) {
                try {
                    recoverDrop(drop, findItem(drop.entityId()));
                } catch (RuntimeException failure) {
                    this.plugin.getLogger().log(java.util.logging.Level.SEVERE,
                        "Could not finish recovering personal drop " + drop.entityId(), failure);
                }
            }
        } finally {
            flushWrites();
        }
    }

    @EventHandler
    public void onEntitiesLoad(final EntitiesLoadEvent event) {
        if (this.legacyDropIds.isEmpty()) return;
        for (var entity : event.getEntities()) {
            if (entity instanceof Item && this.legacyDropIds.contains(entity.getUniqueId())) entity.remove();
        }
    }

    @EventHandler
    public void onEntitiesUnload(final EntitiesUnloadEvent event) {
        for (var entity : event.getEntities()) {
            if (!(entity instanceof Item item)) continue;
            PersonalDrop drop = this.activeDrops.get(item.getUniqueId());
            if (drop != null) waitForChunk(recoverDrop(drop, item));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemMerge(final ItemMergeEvent event) {
        if (this.activeDrops.containsKey(event.getEntity().getUniqueId())
            || this.activeDrops.containsKey(event.getTarget().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityPickupItem(final EntityPickupItemEvent event) {
        PersonalDrop drop = this.activeDrops.get(event.getItem().getUniqueId());
        if (drop == null) {
            return;
        }

        if (!(event.getEntity() instanceof Player player) || !drop.ownerId().equals(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityPickupItemMonitor(final EntityPickupItemEvent event) {
        Item item = event.getItem();
        if (this.activeDrops.containsKey(item.getUniqueId())) {
            // Paper temporarily exposes only the amount that fits, before Inventory.add runs.
            this.pendingPickups.put(item.getUniqueId(), item);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityRemove(final EntityRemoveEvent event) {
        if (!(event.getEntity() instanceof Item item)) return;
        UUID id = item.getUniqueId();
        PersonalDrop drop = this.activeDrops.get(id);
        if (drop == null) return;
        switch (event.getCause()) {
            case PICKUP -> markPickedUp(id);
            case UNLOAD -> waitForChunk(recoverDrop(drop, null));
            case MERGE, DROP, TRANSFORMATION, ENTER_BLOCK -> {
                // The item may already have transferred elsewhere.
                this.plugin.getLogger().warning("Personal drop " + id + " was transferred by " + event.getCause());
                forgetDrop(drop.withState(PersonalDropState.PICKED_UP));
            }
            default -> {
                recoverDrop(drop, null);
                this.plugin.getLogger().warning("Recovered personal drop " + id + " after " + event.getCause());
            }
        }
    }

    @EventHandler
    public void onTickEnd(final ServerTickEndEvent event) {
        for (UUID id : List.copyOf(this.pendingPickups.keySet())) {
            PersonalDrop drop = this.activeDrops.get(id);
            if (drop == null) {
                this.pendingPickups.remove(id);
                continue;
            }
            PersonalDrop updated = settlePickup(drop);
            if (updated != drop) persist(updated);
        }
        if (event.getTickNumber() % 20 == 0) this.pendingWrites.values().removeIf(DropWrite::succeeded);
        if (!this.waitingForChunk.isEmpty()) restoreDropsInEnteredChunks();
    }

    private void waitForChunk(final PersonalDrop drop) {
        Player owner = Bukkit.getPlayer(drop.ownerId());
        if (owner != null && owner.isOnline()) {
            this.waitingForChunk.computeIfAbsent(drop.ownerId(), ignored -> new HashMap<>()).put(drop.entityId(), drop);
        }
    }

    private void restoreDropsInEnteredChunks() {
        for (var owner : List.copyOf(this.waitingForChunk.entrySet())) {
            Player player = Bukkit.getPlayer(owner.getKey());
            if (player == null || !player.isOnline()) {
                this.waitingForChunk.remove(owner.getKey());
                continue;
            }
            ChunkKey current = ChunkKey.of(player.getLocation());
            if (!player.getWorld().isChunkLoaded(current.chunkX(), current.chunkZ())) continue;
            var drops = owner.getValue();
            for (PersonalDrop drop : List.copyOf(drops.values())) {
                Location spawn = drop.spawnLocation();
                if (!current.worldId().equals(drop.spawnWorldId())
                    || current.chunkX() != spawn.getBlockX() >> 4
                    || current.chunkZ() != spawn.getBlockZ() >> 4
                    || isWritePending(drop.entityId())) continue;
                drops.remove(drop.entityId());
                restoreDrop(player, drop);
            }
            if (drops.isEmpty()) this.waitingForChunk.remove(owner.getKey(), drops);
        }
    }

    private PersonalDrop settlePickup(final PersonalDrop drop) {
        Item item = this.pendingPickups.remove(drop.entityId());
        if (item == null) return drop;
        ItemStack remaining = item.getItemStack();
        if (remaining.isEmpty() || remaining.getAmount() == drop.itemStack().getAmount()) return drop;
        PersonalDrop updated = drop.withItem(remaining);
        this.activeDrops.put(drop.entityId(), updated);
        return updated;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryPickupItem(final InventoryPickupItemEvent event) {
        if (this.activeDrops.containsKey(event.getItem().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(final EntityDamageEvent event) {
        if (this.activeDrops.containsKey(event.getEntity().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityCombust(final EntityCombustEvent event) {
        if (this.activeDrops.containsKey(event.getEntity().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerQuit(final PlayerQuitEvent event) {
        UUID owner = event.getPlayer().getUniqueId();
        this.waitingForChunk.remove(owner);
        recoverDrops(owner);
    }

    @EventHandler
    public void onPlayerJoin(final PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
            if (!player.isOnline() || Bukkit.getPlayer(player.getUniqueId()) != player) return;
            restoreDrops(player);
            if (this.visibilityAdapter != null) {
                this.visibilityAdapter.resendClaimedFrameViews(player);
            }
        }, 20L);
    }

    private PersonalDrop spawnDrop(final PersonalDrop storedDrop, final Player owner) {
        return spawnDrop(storedDrop, owner, dropVelocity(storedDrop.spawnLocation().getDirection()));
    }

    private PersonalDrop spawnDrop(final PersonalDrop storedDrop, final Player owner, final Vector velocity) {
        Location spawn = storedDrop.spawnLocation();
        spawn.setWorld(Bukkit.getWorld(storedDrop.spawnWorldId()));
        Item item = spawn.getWorld().dropItem(spawn, storedDrop.itemStack(), droppedItem -> {
            // SQLite is the only persistent copy, including during chunk autosaves.
            droppedItem.setPersistent(false);
            droppedItem.setOwner(owner.getUniqueId());
            droppedItem.setThrower(owner.getUniqueId());
            droppedItem.setCanMobPickup(false);
            droppedItem.setPickupDelay(10);
            droppedItem.setWillAge(false);
            droppedItem.setUnlimitedLifetime(true);
            droppedItem.setVelocity(velocity.clone());
        });

        if (!item.isValid()) {
            item.remove();
            throw new IllegalStateException("Personal drop spawn was cancelled.");
        }
        PersonalDrop activeDrop = storedDrop.activate(item.getUniqueId(), System.currentTimeMillis(), spawn);
        try {
            this.storage.replacePersonalDrop(storedDrop.entityId(), activeDrop);
        } catch (RuntimeException exception) {
            item.remove();
            throw exception;
        }
        this.activeDrops.put(item.getUniqueId(), activeDrop);
        this.visibilityAdapter.hideEntityFromOtherPlayers(item, owner);
        this.visibilityAdapter.showEntityToOwner(item, owner);
        return activeDrop;
    }

    private void restoreDrops(final Player player) {
        if (!isEnabled() || !player.isOnline()) return;
        retryFailedWrites();
        for (PersonalDrop drop : this.storage.getDropsForOwner(
            player.getUniqueId(),
            PersonalDropState.ACTIVE,
            PersonalDropState.PENDING,
            PersonalDropState.RECOVERED
        )) {
            UUID previousEntityId = drop.entityId();
            if (this.activeDrops.containsKey(previousEntityId)) continue;
            DropWrite pending = this.pendingWrites.get(previousEntityId);
            if (pending != null && !pending.succeeded()) {
                if (pending.drop().state() == PersonalDropState.RECOVERED) waitForChunk(pending.drop());
                continue;
            }
            Location spawn = drop.spawnLocation();
            ChunkKey chunk = ChunkKey.of(spawn);
            if (spawn.getWorld().isChunkLoaded(chunk.chunkX(), chunk.chunkZ())) {
                restoreDrop(player, drop);
            } else {
                waitForChunk(drop);
            }
        }
    }

    private void restoreDrop(final Player player, final PersonalDrop drop) {
        UUID previousEntityId = drop.entityId();
        Item previousEntity = findItem(previousEntityId);
        if (previousEntity != null) previousEntity.remove();
        PersonalDrop restoredDrop;
        try {
            restoredDrop = spawnDrop(drop, player);
        } catch (RuntimeException exception) {
            this.plugin.getLogger().log(java.util.logging.Level.SEVERE,
                "Could not restore personal drop " + previousEntityId + ". It remains in storage.", exception);
            return;
        }
        this.plugin.logAdvanced(
            "Restored personal item drop: player=%s, sourceUuid=%s, previousEntityUuid=%s, dropEntityUuid=%s, "
                + "location=%s, item=%s",
            LogDescriptions.player(player),
            drop.lootSourceId(),
            previousEntityId,
            restoredDrop.entityId(),
            LogDescriptions.location(drop.spawnLocation()),
            LogDescriptions.item(drop.itemStack())
        );
    }

    private void recoverDrops(final UUID ownerId) {
        for (PersonalDrop drop : List.copyOf(this.activeDrops.values())) {
            if (drop.ownerId().equals(ownerId)) {
                recoverDrop(drop, findItem(drop.entityId()));
            }
        }
    }

    private PersonalDrop recoverDrop(final PersonalDrop active, final Item item) {
        PersonalDrop drop = settlePickup(active).withState(PersonalDropState.RECOVERED);
        try {
            forgetDrop(drop);
        } finally {
            if (item != null) item.remove();
        }
        this.plugin.logAdvanced(
            "Recovered personal item drop: ownerUuid=%s, sourceUuid=%s, dropEntityUuid=%s, location=%s, item=%s",
            drop.ownerId(),
            drop.lootSourceId(),
            drop.entityId(),
            LogDescriptions.location(drop.spawnLocation()),
            LogDescriptions.item(drop.itemStack())
        );
        return drop;
    }

    private void markPickedUp(final UUID entityId) {
        PersonalDrop drop = this.activeDrops.get(entityId);
        if (drop == null) return;

        forgetDrop(drop.withState(PersonalDropState.PICKED_UP));
        this.plugin.logAdvanced(
            "Personal item drop picked up: ownerUuid=%s, sourceUuid=%s, dropEntityUuid=%s, location=%s, item=%s",
            drop.ownerId(),
            drop.lootSourceId(),
            drop.entityId(),
            LogDescriptions.location(drop.spawnLocation()),
            LogDescriptions.item(drop.itemStack())
        );
    }

    private void forgetDrop(final PersonalDrop drop) {
        UUID entityId = drop.entityId();
        this.activeDrops.remove(entityId);
        this.pendingPickups.remove(entityId);
        persist(drop);
        if (this.visibilityAdapter != null) this.visibilityAdapter.unregisterEntity(entityId);
    }

    private void persist(final PersonalDrop drop) {
        CompletableFuture<Void> write;
        try {
            write = this.storage.persistPersonalDropAsync(drop);
        } catch (RuntimeException failure) {
            write = CompletableFuture.failedFuture(failure);
        }
        this.pendingWrites.put(drop.entityId(), new DropWrite(drop, write));
        write.whenComplete((ignored, failure) -> {
            if (failure != null) {
                this.plugin.getLogger().log(java.util.logging.Level.SEVERE,
                    "Could not persist personal drop " + drop.entityId() + ". Retaining latest state.", failure);
            }
        });
    }

    private boolean isWritePending(final UUID id) {
        DropWrite pending = this.pendingWrites.get(id);
        return pending != null && !pending.succeeded();
    }

    private void retryFailedWrites() {
        for (DropWrite write : List.copyOf(this.pendingWrites.values())) {
            if (write.result().isCompletedExceptionally()) persist(write.drop());
        }
    }

    private void flushWrites() {
        for (DropWrite write : this.pendingWrites.values()) write.awaitSuccess();
        retryFailedWrites();
        for (DropWrite write : this.pendingWrites.values()) {
            if (!write.awaitSuccess()) {
                try {
                    this.storage.retainUnsavedDrop(write.drop());
                } catch (RuntimeException failure) {
                    this.plugin.getLogger().log(java.util.logging.Level.SEVERE,
                        "Could not preserve personal drop " + write.drop().entityId(), failure);
                }
            }
        }
        this.pendingWrites.clear();
    }

    private record DropWrite(PersonalDrop drop, CompletableFuture<Void> result) {
        boolean succeeded() {
            return this.result.isDone() && !this.result.isCompletedExceptionally();
        }

        boolean awaitSuccess() {
            return this.result.handle((ignored, failure) -> failure == null).join();
        }
    }

    private boolean hasActiveDrop(final UUID ownerId, final UUID sourceId) {
        for (PersonalDrop drop : this.activeDrops.values()) {
            if (drop.ownerId().equals(ownerId) && drop.lootSourceId().equals(sourceId)) {
                return true;
            }
        }
        return false;
    }

    private void expireTimedOutDrops() {
        retryFailedWrites();
        long timeoutMillis = this.plugin.settings().personalDrops().timeoutSeconds() * 1000L;
        long now = System.currentTimeMillis();
        for (PersonalDrop drop : List.copyOf(this.activeDrops.values())) {
            if (now - drop.creationTimestamp() >= timeoutMillis) {
                timeoutDrop(drop);
            }
        }
    }

    private static PersonalDrop pendingDrop(
        final Player player,
        final UUID sourceId,
        final ItemStack loot,
        final Location spawnLocation
    ) {
        return new PersonalDrop(
            UUID.randomUUID(),
            player.getUniqueId(),
            sourceId,
            loot,
            spawnLocation,
            System.currentTimeMillis(),
            PersonalDropState.PENDING
        );
    }

    private void timeoutDrop(final PersonalDrop drop) {
        if (this.plugin.settings().personalDrops().timeoutAction()
            == top.diaoyugan.perPlayerLoot.config.PluginSettings.TimeoutAction.EXPIRE) {
            forgetDrop(drop.withState(PersonalDropState.EXPIRED));
            Item item = findItem(drop.entityId());
            if (item != null) {
                item.remove();
            }
            this.plugin.logAdvanced(
                "Expired personal item drop permanently: ownerUuid=%s, sourceUuid=%s, dropEntityUuid=%s, "
                    + "location=%s, item=%s",
                drop.ownerId(),
                drop.lootSourceId(),
                drop.entityId(),
                LogDescriptions.location(drop.spawnLocation()),
                LogDescriptions.item(drop.itemStack())
            );
            return;
        }

        recoverDrop(drop, findItem(drop.entityId()));
    }

    private Item findItem(final UUID entityId) {
        for (org.bukkit.World world : Bukkit.getWorlds()) {
            org.bukkit.entity.Entity entity = world.getEntity(entityId);
            if (entity instanceof Item item) {
                return item;
            }
        }
        return null;
    }

    private static Location dropLocation(final ItemFrame itemFrame) {
        Location base = itemFrame.getLocation().add(0.5, 0.5, 0.5);
        Vector direction = faceVector(itemFrame.getFacing());
        return base.add(direction.clone().multiply(0.35)).setDirection(direction);
    }

    private static Vector dropVelocity(final Vector direction) {
        if (direction.lengthSquared() < 0.001) {
            return new Vector(0, 0.12, 0.12);
        }
        return direction.normalize().multiply(0.12).setY(0.12);
    }

    private static Vector faceVector(final BlockFace face) {
        return new Vector(face.getModX(), face.getModY(), face.getModZ());
    }
}

