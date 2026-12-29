package top.diaoyugan.perPlayerLoot.listener;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

enum LootSeed {
    CONTAINER(1),
    ARCHAEOLOGY(2);

    private final byte sourceType;

    LootSeed(final int sourceType) {
        this.sourceType = (byte) sourceType;
    }

    long derive(final String sourceKey, final UUID playerId, final long tableSeed, final boolean includeTableSeed) {
        byte[] key = sourceKey.getBytes(StandardCharsets.UTF_8);
        // Big-endian, fixed-width fields. Vanilla uses zero for an unspecified table seed.
        byte[] input = ByteBuffer.allocate(1 + Integer.BYTES + key.length + 3 * Long.BYTES)
            .put(this.sourceType)
            .putInt(key.length)
            .put(key)
            .putLong(playerId.getMostSignificantBits())
            .putLong(playerId.getLeastSignificantBits())
            .putLong(includeTableSeed ? tableSeed : 0L)
            .array();
        try {
            return ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(input)).getLong();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
