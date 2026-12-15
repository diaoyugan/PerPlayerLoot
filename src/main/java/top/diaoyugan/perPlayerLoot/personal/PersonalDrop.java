package top.diaoyugan.perPlayerLoot.personal;

import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

public record PersonalDrop(
    UUID entityId,
    UUID ownerId,
    UUID lootSourceId,
    ItemStack itemStack,
    Location spawnLocation,
    UUID spawnWorldId,
    long creationTimestamp,
    PersonalDropState state
) {

    public PersonalDrop {
        itemStack = itemStack.clone();
        spawnLocation = spawnLocation.clone();
    }

    public PersonalDrop(
        final UUID entityId, final UUID ownerId, final UUID lootSourceId, final ItemStack itemStack,
        final Location spawnLocation, final long creationTimestamp, final PersonalDropState state
    ) {
        this(entityId, ownerId, lootSourceId, itemStack, spawnLocation, worldId(spawnLocation),
            creationTimestamp, state);
    }

    private static UUID worldId(final Location location) {
        World world = location.getWorld();
        return world == null ? null : world.getUID();
    }

    @Override
    public ItemStack itemStack() {
        return this.itemStack.clone();
    }

    @Override
    public Location spawnLocation() {
        return this.spawnLocation.clone();
    }

    PersonalDrop activate(final UUID newEntityId, final long now, final Location spawn) {
        return new PersonalDrop(
            newEntityId,
            this.ownerId,
            this.lootSourceId,
            this.itemStack,
            spawn,
            this.spawnWorldId,
            now,
            PersonalDropState.ACTIVE
        );
    }

    PersonalDrop withItem(final ItemStack remaining) {
        return new PersonalDrop(this.entityId, this.ownerId, this.lootSourceId, remaining,
            this.spawnLocation, this.spawnWorldId, this.creationTimestamp, this.state);
    }

    PersonalDrop withState(final PersonalDropState newState) {
        return new PersonalDrop(
            this.entityId,
            this.ownerId,
            this.lootSourceId,
            this.itemStack,
            this.spawnLocation,
            this.spawnWorldId,
            this.creationTimestamp,
            newState
        );
    }
}

