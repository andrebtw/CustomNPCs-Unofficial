package noppes.npcs.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import noppes.npcs.bank.Bank;
import noppes.npcs.bank.BankRegistry;

/** {@code /noppes bank list} (new): {@code <id>: <name> (public|private, <n> cells)} per bank. */
public final class CmdBank {

    private CmdBank() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("bank")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("list").executes(CmdBank::list));
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        var banks = BankRegistry.get(context.getSource().getServer()).banks();
        for (Bank bank : banks) {
            String text = bank.id() + ": " + bank.name() + " (" + (bank.isPublic() ? "public" : "private") + ", "
                    + bank.cells().size() + " cells)";
            context.getSource().sendSuccess(() -> Component.literal(text), false);
        }
        return banks.size();
    }
}
