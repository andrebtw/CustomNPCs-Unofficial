package noppes.npcs.world;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.TicketStorage;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.common.world.chunk.TicketHelper;
import noppes.npcs.CustomNpcs;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * The chunk loader job's tickets (replaces 1.12.2 {@code ChunkController} on {@code ForgeChunkManager}): one NeoForge
 * ticket controller, {@code customnpcs:chunk_loader}, whose tickets are owned by the NPC's UUID. Server thread only.
 *
 * <p>{@link #held} is what this class claimed per owner. At world load the controller's validation keeps every entity
 * ticket and records it as inherited; an NPC that is a chunk loader re-claims on its first tick, and
 * {@link #sweep} releases the inherited tickets whose owner has not by 600 ticks after server start (their NPC no
 * longer exists, or is no longer a chunk loader). A re-claim also releases inherited chunks outside the new set.
 */
public final class NpcChunkTickets {

    public static final Identifier ID = Identifier.fromNamespaceAndPath(CustomNpcs.MODID, "chunk_loader");

    public static final TicketController CONTROLLER = new TicketController(ID, NpcChunkTickets::validate);

    /** Chunks and dimension of the tickets claimed for an owner. */
    private record Held(ResourceKey<Level> dimension, Set<Long> chunks) {}

    private static final Map<UUID, Held> HELD = new HashMap<>();
    /** Owners inherited from the saved world that have not claimed since. */
    private static final Set<UUID> UNCLAIMED = new HashSet<>();
    private static long startTick;

    private NpcChunkTickets() {}

    public static void register(RegisterTicketControllersEvent event) {
        event.register(CONTROLLER);
    }

    /** Validation at world load: every entity ticket is kept and remembered until its NPC claims or the sweep. */
    private static void validate(ServerLevel level, TicketHelper helper) {
        helper.getEntityTickets().forEach((owner, set) -> {
            Set<ChunkPos> chunks = new HashSet<>();
            set.normal().forEach(chunk -> chunks.add(new ChunkPos(chunk)));
            set.naturalSpawning().forEach(chunk -> chunks.add(new ChunkPos(chunk)));
            inherit(level.dimension(), owner, chunks);
        });
    }

    /** Remembers tickets of {@code owner} as found in the saved world (see {@link #sweep}). */
    public static void inherit(ResourceKey<Level> dimension, UUID owner, Set<ChunkPos> chunks) {
        Held held = HELD.computeIfAbsent(owner, key -> new Held(dimension, new LongOpenHashSet()));
        for (ChunkPos chunk : chunks) {
            held.chunks().add(chunk.toLong());
        }
        UNCLAIMED.add(owner);
    }

    /**
     * Server starting. Only records the start tick: the controller's validation has already run by now (vanilla's
     * {@code loadLevel} precedes {@code ServerStartingEvent}) and its inherited tickets must survive until the sweep.
     * State is cleared in {@link #serverStopped}.
     */
    public static void serverStarted(MinecraftServer server) {
        startTick = server.getTickCount();
    }

    public static void serverStopped() {
        HELD.clear();
        UNCLAIMED.clear();
    }

    /** Server tick: {@link #sweep} against the real start. */
    public static void tick(MinecraftServer server) {
        if (!UNCLAIMED.isEmpty()) {
            sweep(server, server.getTickCount(), startTick);
        }
    }

    /**
     * Releases the tickets inherited from the saved world that no NPC has claimed, once {@code tick} is
     * {@link noppes.npcs.roles.JobChunkLoader#STALE_TICKS} or more after {@code start}.
     */
    public static void sweep(MinecraftServer server, long tick, long start) {
        if (tick - start < noppes.npcs.roles.JobChunkLoader.STALE_TICKS) {
            return;
        }
        for (UUID owner : Set.copyOf(UNCLAIMED)) {
            release(server, owner);
        }
    }

    /** The 3x3 (or any set of) chunks the NPC holds, replacing what it held before: forced added, left behind released. */
    public static void claim(EntityCustomNpc npc, Set<ChunkPos> wanted) {
        if (npc.level() instanceof ServerLevel level) {
            claim(level, npc.getUUID(), wanted);
        }
    }

    public static void claim(ServerLevel level, UUID owner, Set<ChunkPos> wanted) {
        Held held = HELD.get(owner);
        if (held != null && !held.dimension().equals(level.dimension())) {
            release(level.getServer(), owner);
            held = null;
        }
        if (held == null) {
            held = new Held(level.dimension(), new LongOpenHashSet());
            HELD.put(owner, held);
        }
        UNCLAIMED.remove(owner);
        Set<Long> wantedLongs = new HashSet<>();
        for (ChunkPos chunk : wanted) {
            long packed = chunk.toLong();
            wantedLongs.add(packed);
            if (held.chunks().add(packed)) {
                CONTROLLER.forceChunk(level, owner, chunk.x, chunk.z, true, false);
            }
        }
        for (Iterator<Long> it = held.chunks().iterator(); it.hasNext();) {
            long packed = it.next();
            if (!wantedLongs.contains(packed)) {
                ChunkPos chunk = new ChunkPos(packed);
                CONTROLLER.forceChunk(level, owner, chunk.x, chunk.z, false, false);
                it.remove();
            }
        }
    }

    /** Releases every chunk the NPC holds. */
    public static void release(EntityCustomNpc npc) {
        if (!npc.level().isClientSide() && npc.level().getServer() != null) {
            release(npc.level().getServer(), npc.getUUID());
        }
    }

    public static void release(MinecraftServer server, UUID owner) {
        UNCLAIMED.remove(owner);
        Held held = HELD.remove(owner);
        if (held == null) {
            return;
        }
        ServerLevel level = server.getLevel(held.dimension());
        if (level == null) {
            return;
        }
        for (long packed : held.chunks()) {
            ChunkPos chunk = new ChunkPos(packed);
            CONTROLLER.forceChunk(level, owner, chunk.x, chunk.z, false, false);
        }
    }

    /** The chunks held for {@code owner}. */
    public static Set<ChunkPos> held(UUID owner) {
        Set<ChunkPos> chunks = new HashSet<>();
        Held held = HELD.get(owner);
        if (held != null) {
            held.chunks().forEach(packed -> chunks.add(new ChunkPos(packed)));
        }
        return chunks;
    }

    /** Test helper: true when any controller ticket holds the chunk (it asks the level's ticket manager). */
    public static boolean isForced(ServerLevel level, ChunkPos pos) {
        @Nullable TicketStorage storage = level.getDataStorage().get(TicketStorage.TYPE);
        if (storage == null) {
            return false;
        }
        return storage.getTickets(pos.toLong()).stream()
                .anyMatch(ticket -> ticket.getType().equals(NeoForgeMod.ENTITY_TICKET.value()));
    }

    /**
     * Test helper: removes {@code owner}'s ticket on the chunk straight from the controller and says whether it
     * still held one (the controller's own bookkeeping, not this class's).
     */
    public static boolean dropOwnedTicket(ServerLevel level, UUID owner, ChunkPos pos) {
        return CONTROLLER.forceChunk(level, owner, pos.x, pos.z, false, false);
    }

    /**
     * Test helper: says whether {@code owner} still holds a controller ticket on the chunk, without changing it (a
     * ticket found by the probe is put back, so a leak stays visible to retried assertions).
     */
    public static boolean ownsTicket(ServerLevel level, UUID owner, ChunkPos pos) {
        boolean owned = dropOwnedTicket(level, owner, pos);
        if (owned) {
            CONTROLLER.forceChunk(level, owner, pos.x, pos.z, true, false);
        }
        return owned;
    }
}
