package noppes.npcs.roles;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import noppes.npcs.roles.data.SpawnerEntry;
import noppes.npcs.roles.data.SpawnerSettings;
import org.junit.jupiter.api.Test;

class SpawnerSettingsTest {

    private static CompoundTag snbt(String text) throws Exception {
        return TagParser.parseCompoundFully(text);
    }

    private static JobSpawner read(String root) throws Exception {
        JobSpawner job = new JobSpawner(null);
        job.read(snbt(root));
        return job;
    }

    @Test
    void currentKeysRoundTrip() throws Exception {
        String root = "{SpawnerId:\"Ab3dE6g8\","
                + " SettingWhenAlive:{SpawnType:2, Offset:[I;1,2,3], DespawnOnTargetLost:1b, SpawnMaximum:5,"
                + " DataEntitys:[{tab:1, name:\"GtA\"}, {id:\"minecraft:zombie\", DataVersion:1343, Health:20.0f}]},"
                + " SettingWhenDead:{SpawnType:1, Offset:[I;0,-1,0], DespawnOnTargetLost:0b, SpawnMaximum:10,"
                + " DataEntitys:[]}, SettingDistance:40, SpawnerCooldownSetting:4000L, IsExactOffsetSpawn:1b,"
                + " DespawnInReset:0b}";
        JobSpawner job = read(root);
        assertEquals("Ab3dE6g8", job.id());
        assertEquals(40, job.distance());
        assertEquals(4000L, job.cooldownSetting());
        assertTrue(job.exact());
        assertFalse(job.despawnInReset());
        SpawnerSettings alive = job.settings(false);
        assertEquals(2, alive.spawnType);
        assertArrayEquals(new int[] {1, 2, 3}, alive.offset);
        assertTrue(alive.despawnOnTargetLost);
        assertEquals(5, alive.maximum);
        assertEquals(2, alive.entries().size());
        SpawnerEntry clone = alive.entries().get(0);
        assertTrue(clone.isClone());
        assertEquals(1, clone.tab());
        assertEquals("GtA", clone.name());
        assertEquals(1, clone.count());
        SpawnerEntry entity = alive.entries().get(1);
        assertFalse(entity.isClone());
        assertEquals("minecraft:zombie", entity.entity().getStringOr("id", ""));
        SpawnerSettings dead = job.settings(true);
        assertEquals(1, dead.spawnType);
        assertArrayEquals(new int[] {0, -1, 0}, dead.offset);
        assertFalse(dead.despawnOnTargetLost);
        assertTrue(dead.entries().isEmpty());
        assertEquals(snbt(root), job.write());
    }

    @Test
    void oldFormLoadsIntoBothSets() throws Exception {
        JobSpawner job = read("{SpawnerId:\"oldform1\", SpawnerWhenAlive:1, SpawnerWhenDead:2,"
                + " OffsetWhenAlive:[I;4,5,6], OffsetWhenDead:[I;7,8,9],"
                + " DataEntitysWhenAlive:[{tab:2, name:\"GtB\"}], DataEntitysWhenDead:[{id:\"minecraft:pig\"}],"
                + " DespawnOnTargetLostWhenAlive:0b, DespawnOnTargetLostWhenDead:1b, SpawnerCooldownSetting:5000L,"
                + " DespawnInReset:1b, SettingDistance:30}");
        SpawnerSettings alive = job.settings(false);
        SpawnerSettings dead = job.settings(true);
        assertEquals(1, alive.spawnType);
        assertArrayEquals(new int[] {4, 5, 6}, alive.offset);
        assertFalse(alive.despawnOnTargetLost);
        assertEquals(1, alive.entries().size());
        assertEquals("GtB", alive.entries().get(0).name());
        assertEquals(2, alive.entries().get(0).tab());
        assertEquals(2, dead.spawnType);
        assertArrayEquals(new int[] {7, 8, 9}, dead.offset);
        assertTrue(dead.despawnOnTargetLost);
        assertEquals(1, dead.entries().size());
        assertEquals("minecraft:pig", dead.entries().get(0).entity().getStringOr("id", ""));
        assertEquals(5000L, job.cooldownSetting());
        assertTrue(job.despawnInReset());
        assertEquals(30, job.distance());
        // Saved in the current form only.
        CompoundTag saved = job.write();
        assertTrue(saved.contains("SettingWhenAlive"));
        assertFalse(saved.contains("SpawnerWhenAlive"));
        assertFalse(saved.contains("DataEntitysWhenDead"));
        assertEquals(1, saved.getCompoundOrEmpty("SettingWhenAlive").getIntOr("SpawnType", -1));
    }

    @Test
    void oldestFormLoadsIntoTheDeadOrAliveSet() throws Exception {
        JobSpawner dies = read("{SpawnerDoesntDie:1b, SpawnerNBT1:{id:\"Zombie\"}, SpawnerNBT2:{id:\"Pig\"},"
                + " SpawnerType:2, SpawnerXOffset:3, SpawnerYOffset:1, SpawnerZOffset:-2, DespawnOnTargetLost:1b,"
                + " SpawnerCooldownSetting:9000L, DespawnInReset:0b}");
        SpawnerSettings dead = dies.settings(true);
        assertEquals(2, dead.spawnType);
        assertArrayEquals(new int[] {3, 1, -2}, dead.offset);
        assertTrue(dead.despawnOnTargetLost);
        assertEquals(2, dead.entries().size());
        assertEquals("Zombie", dead.entries().get(0).entity().getStringOr("id", ""));
        assertEquals("Pig", dead.entries().get(1).entity().getStringOr("id", ""));
        assertTrue(dies.settings(false).entries().isEmpty());
        // 1.12.2: the oldest form has fixed settings, whatever other keys say.
        assertEquals(3000L, dies.cooldownSetting());
        assertTrue(dies.despawnInReset());
        assertFalse(dies.exact());
        assertEquals(60, dies.distance());

        JobSpawner lives = read("{SpawnerDoesntDie:0b, SpawnerNBT3:{id:\"Cow\"}, SpawnerType:1, SpawnerXOffset:5}");
        assertEquals(1, lives.settings(false).entries().size());
        assertEquals(1, lives.settings(false).spawnType);
        assertEquals(5, lives.settings(false).offset[0]);
        assertFalse(lives.settings(false).despawnOnTargetLost);
        assertTrue(lives.settings(true).entries().isEmpty());
    }

    @Test
    void eightEntriesLoadAsSeven() throws Exception {
        StringBuilder entries = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            entries.append(i == 0 ? "" : ", ").append("{tab:1, name:\"Gt").append(i).append("\"}");
        }
        JobSpawner job = read("{SettingWhenAlive:{DataEntitys:[" + entries + "]}, SettingWhenDead:{DataEntitys:["
                + entries + "]}}");
        assertEquals(7, job.settings(false).entries().size());
        assertEquals("Gt6", job.settings(false).entries().get(6).name());
        assertEquals(7, job.settings(true).entries().size());
        assertEquals(7, job.write().getCompoundOrEmpty("SettingWhenAlive").getListOrEmpty("DataEntitys").size());
    }

    @Test
    void freshJobDefaultsAndRandomId() throws Exception {
        JobSpawner fresh = new JobSpawner(null);
        assertEquals(60, fresh.distance());
        assertEquals(3000L, fresh.cooldownSetting());
        assertTrue(fresh.despawnInReset());
        assertFalse(fresh.exact());
        assertTrue(fresh.settings(false).despawnOnTargetLost);
        assertTrue(fresh.id().matches("[A-Za-z0-9]{8}"), fresh.id());

        // 1.12.2 getters: an absent number or flag is 0 or false; an absent id gets a new random one.
        JobSpawner bare = read("{SettingWhenAlive:{DataEntitys:[{tab:1, name:\"GtA\"}]}}");
        assertTrue(bare.id().matches("[A-Za-z0-9]{8}"), bare.id());
        assertEquals(0L, bare.cooldownSetting());
        assertFalse(bare.despawnInReset());
        assertEquals(60, bare.distance());
        assertFalse(bare.settings(false).despawnOnTargetLost);
        assertEquals(10, bare.settings(false).maximum);
    }
}
