package noppes.npcs.items;

import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.player.Player;

/** Constants and checks shared by the tool items (1.12.2 config values until a config slice). */
public final class NpcItemRules {

    /** 1.12.2 {@code SoulStoneAnimals}. */
    public static final boolean SOULSTONE_ANIMALS = true;
    /** 1.12.2 {@code SoulStoneNPCs}. */
    public static final boolean SOULSTONE_NPCS = false;
    /** 1.12.2 {@code NpcNavRange}, in blocks. */
    public static final int NPC_NAV_RANGE = 32;

    private NpcItemRules() {}

    /** Tools (cloner, pather, teleporter) need game master permission, as the wand does. */
    public static boolean isGamemaster(Player player) {
        return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }
}
