package noppes.npcs.command;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import noppes.npcs.CustomNpcs;

/** {@code /noppes config freezenpcs [true|false]} (1.12.2 {@code CmdConfig}; only {@code freezenpcs} is ported). */
public final class CmdConfig {

    private CmdConfig() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("config")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("freezenpcs")
                        .executes(CmdConfig::query)
                        .then(Commands.argument("value", BoolArgumentType.bool()).executes(CmdConfig::set)));
    }

    private static int query(CommandContext<CommandSourceStack> context) {
        context.getSource().sendSuccess(() -> Component.literal("Frozen NPCs: " + CustomNpcs.freezeNpcs), false);
        return 1;
    }

    private static int set(CommandContext<CommandSourceStack> context) {
        boolean value = BoolArgumentType.getBool(context, "value");
        CustomNpcs.freezeNpcs = value;
        context.getSource().sendSuccess(() -> Component.literal("FrozenNPCs is now " + value), false);
        return 1;
    }
}
