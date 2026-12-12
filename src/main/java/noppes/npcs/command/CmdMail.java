package noppes.npcs.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Collection;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import noppes.npcs.mail.Mails;
import noppes.npcs.mail.PlayerMail;
import noppes.npcs.registry.NpcAttachments;

/**
 * {@code /noppes mail list <player> | send <players> <subject> <text>} (new). {@code send} delivers a one-page letter
 * from the source (its name, and its UUID when it is a player) with the usual 2 to 5 minute delay.
 */
public final class CmdMail {

    private CmdMail() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("mail")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("list").then(Commands.argument("player", EntityArgument.player())
                        .executes(CmdMail::list)))
                .then(Commands.literal("send").then(Commands.argument("players", EntityArgument.players())
                        .then(Commands.argument("subject", StringArgumentType.string())
                                .then(Commands.argument("text", StringArgumentType.greedyString())
                                        .executes(CmdMail::send)))));
    }

    private static int list(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        List<PlayerMail> mails = player.getData(NpcAttachments.MAIL_DATA).mails();
        long now = System.currentTimeMillis();
        for (PlayerMail mail : mails) {
            String state = !Mails.arrived(mail, now, player.isCreative()) ? "on its way" : mail.read() ? "read" : "unread";
            String text = mail.receivedAt() + ": \"" + mail.subject() + "\" from " + mail.sender() + " (" + state + ")";
            context.getSource().sendSuccess(() -> Component.literal(text), false);
        }
        return mails.size();
    }

    private static int send(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "players");
        PlayerMail mail = new PlayerMail();
        mail.setSubject(StringArgumentType.getString(context, "subject"));
        mail.setSender(source.getTextName());
        if (source.getEntity() instanceof ServerPlayer sender) {
            mail.setSenderUuid(sender.getUUID());
        }
        mail.setPages(List.of(StringArgumentType.getString(context, "text")));
        for (ServerPlayer player : players) {
            Mails.send(source.getServer(), player.getUUID(), mail, source.getLevel().getRandom());
            source.sendSuccess(() -> Component.literal("Mail sent to \"" + player.getName().getString() + "\""), false);
        }
        return players.size();
    }
}
