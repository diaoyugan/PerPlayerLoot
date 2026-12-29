package top.diaoyugan.perPlayerLoot.listener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LootSeedTest {
    private static final UUID PLAYER = UUID.fromString("01234567-89ab-cdef-fedc-ba9876543210");

    @Test
    void stableSha256VectorsForBothSourceTypes() {
        String key = "世界;12;-34;56";
        long seed = -123456789012345L;
        assertEquals(-6538652337340470799L, LootSeed.CONTAINER.derive(key, PLAYER, seed, false));
        assertEquals(1373021937344958609L, LootSeed.CONTAINER.derive(key, PLAYER, seed, true));
        assertEquals(-1877234996621722732L, LootSeed.ARCHAEOLOGY.derive(key, PLAYER, seed, false));
        assertEquals(700466693092046503L, LootSeed.ARCHAEOLOGY.derive(key, PLAYER, seed, true));
    }

    @Test
    void includesTheEntireSourceKeyAndBothHalvesOfThePlayerId() {
        UUID high = new UUID(PLAYER.getMostSignificantBits() ^ Long.MIN_VALUE, PLAYER.getLeastSignificantBits());
        UUID low = new UUID(PLAYER.getMostSignificantBits(), PLAYER.getLeastSignificantBits() ^ Long.MIN_VALUE);
        for (LootSeed type : LootSeed.values()) {
            long seed = type.derive("Aa", PLAYER, 0, false);
            // "Aa" and "BB" collide under String.hashCode().
            assertNotEquals(seed, type.derive("BB", PLAYER, 0, false));
            assertNotEquals(seed, type.derive("Aa", high, 0, false));
            assertNotEquals(seed, type.derive("Aa", low, 0, false));
        }
    }

    @Test
    void originalSeedIsOptionalAndZeroMeansUnspecified() {
        for (LootSeed type : LootSeed.values()) {
            long unseeded = type.derive("left", PLAYER, 123, false);
            assertEquals(unseeded, type.derive("left", PLAYER, -1, false));
            assertEquals(unseeded, type.derive("left", PLAYER, 0, true));
            long seeded = type.derive("left", PLAYER, 123, true);
            assertNotEquals(unseeded, seeded);
            assertNotEquals(seeded, type.derive("left", PLAYER, Long.MIN_VALUE | 123, true));
        }
    }

    @Test
    void firstRollsStayBalancedAcrossPlayersAndAdjacentSources() {
        // Fixed inputs make the chi-square regression repeatable. Paper's seeded RNG uses
        // the same nextInt(bound) sequence as java.util.Random.
        int samples = 16384;
        for (boolean inherit : new boolean[] {false, true}) {
            for (int id = 0; id < 8; id++) {
                UUID player = new UUID((long) id << 60, 1);
                int[] counts = new int[8];
                for (int x = 0; x < samples; x++) {
                    long seed = LootSeed.CONTAINER.derive(PLAYER + ";" + x + ";64;0", player, 42, inherit);
                    counts[new Random(seed).nextInt(counts.length)]++;
                }
                double expected = (double) samples / counts.length;
                double chiSquare = 0;
                for (int count : counts) chiSquare += (count - expected) * (count - expected) / expected;
                // 7 degrees of freedom, upper 0.01% critical value.
                assertTrue(chiSquare < 29.88, player + " inherit=" + inherit + " chi-square=" + chiSquare);
            }
        }
    }
}
