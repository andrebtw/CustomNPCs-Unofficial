package noppes.npcs.util;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import noppes.npcs.CustomNpcs;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * An NPC speaking a line to one player (1.12.2 {@code EntityNPCInterface.say}). 1.12.2 sent a chat bubble packet and
 * the client added the chat line {@code <npc name>: <text>} (1.12.2 {@code Client.packetChatBubble}); the port sends
 * that chat line from the server, and the bubble comes with stage 4.
 */
public final class NpcLines {

    /** Sound ids already reported as unknown (logged once each). */
    private static final Set<String> UNKNOWN_SOUNDS = ConcurrentHashMap.newKeySet();

    private NpcLines() {}

    /** {@link #format(String, String, String)} with the player's and the NPC's names. */
    public static String format(String text, ServerPlayer player, EntityCustomNpc npc) {
        return format(text, player.getName().getString(), npc.display.getName());
    }

    /**
     * 1.12.2 {@code NoppesStringUtils.formatText}: {@code {player}} and {@code @p} become the player's name,
     * {@code @npc} the NPC's, and {@code &} the section sign.
     */
    public static String format(String text, String playerName, String npcName) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return text.replace("{player}", playerName).replace("@p", playerName).replace("@npc", npcName)
                .replace("&", "§");
    }

    /** 1.12.2: a line of only spaces and tabs is not shown. */
    public static boolean isBlank(@Nullable String text) {
        return text == null || text.replace(" ", "").replace("\t", "").isEmpty();
    }

    /**
     * Says {@code text} to {@code player} when the NPC can see them (1.12.2 order): a non-empty {@code sound} is played
     * at the NPC to that player only, then a text that is not blank is sent as {@code <npc name>: <text>}.
     */
    public static void say(EntityCustomNpc npc, ServerPlayer player, @Nullable String text, @Nullable String sound) {
        if (!npc.hasLineOfSight(player)) {
            return;
        }
        if (sound != null && !sound.isEmpty()) {
            Holder<SoundEvent> event = soundById(sound);
            if (event != null) {
                player.connection.send(new ClientboundSoundPacket(event, SoundSource.NEUTRAL, npc.getX(), npc.getY(),
                        npc.getZ(), 1.0f, npc.getVoicePitch(), npc.getRandom().nextLong()));
            }
        }
        if (!isBlank(text)) {
            player.sendSystemMessage(Component.literal(npc.display.getName() + ": " + format(text, player, npc)));
        }
    }

    /** The registered sound; null (logged once per id) for an unknown or malformed id. */
    @Nullable
    private static Holder<SoundEvent> soundById(String id) {
        Identifier location = Identifier.tryParse(id);
        Holder<SoundEvent> event = location == null ? null
                : BuiltInRegistries.SOUND_EVENT.get(location).<Holder<SoundEvent>>map(h -> h).orElse(null);
        if (event == null && UNKNOWN_SOUNDS.add(id)) {
            CustomNpcs.LOGGER.warn("NPC line: unknown sound \"{}\" skipped", id);
        }
        return event;
    }
}
