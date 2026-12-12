package noppes.npcs.money;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /moneynpc get <money|donat> [<player>] | set|add <money|donat> <players> <value> | pay <player> <value>}
 * (1.12.2 {@code CmdMoney}). Anyone may read their own balance and pay; reading another's balance, {@code set} and
 * {@code add} need gamemaster. Replies are translatable ({@code command.money.*}). Fixes over 1.12.2: {@code get donat}
 * shows the donations, and a change that would leave {@code 0..MAX} (a payment into a full purse too) is refused.
 */
public final class CmdMoney {

    static final String COINS = "€";
    static final String DONATIONS = "₱";
    /** 1.12.2 {@code CoinCommission}: percent of a payment, at least one coin. */
    static final int COMMISSION_PERCENT = 5;

    private static final DynamicCommandExceptionType OVERFLOW = new DynamicCommandExceptionType(
            max -> Component.literal("Balance would exceed " + max));
    private static final DynamicCommandExceptionType SHORT = new DynamicCommandExceptionType(
            message -> (Component) message);

    private CmdMoney() {}

    /** Which balance a verb works on. */
    private enum Kind {
        MONEY("money", COINS), DONAT("donat", DONATIONS);

        final String word;
        final String symbol;

        Kind(String word, String symbol) {
            this.word = word;
            this.symbol = symbol;
        }

        long balance(PlayerMoney money) {
            return this == MONEY ? money.coins() : money.donat();
        }

        boolean add(PlayerMoney money, long delta) {
            return this == MONEY ? money.addCoins(delta) : money.addDonat(delta);
        }

        void set(PlayerMoney money, long value) {
            if (this == MONEY) {
                money.setCoins(value);
            } else {
                money.setDonat(value);
            }
        }
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("moneynpc");
        LiteralArgumentBuilder<CommandSourceStack> get = Commands.literal("get");
        LiteralArgumentBuilder<CommandSourceStack> set = Commands.literal("set")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
        LiteralArgumentBuilder<CommandSourceStack> add = Commands.literal("add")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
        for (Kind kind : Kind.values()) {
            get.then(Commands.literal(kind.word)
                    .executes(c -> getOwn(c, kind))
                    .then(Commands.argument("player", EntityArgument.player())
                            .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                            .executes(c -> getOther(c, kind))));
            set.then(Commands.literal(kind.word).then(Commands.argument("players", EntityArgument.players())
                    .then(Commands.argument("value", IntegerArgumentType.integer(0, (int) PlayerMoney.MAX))
                            .executes(c -> change(c, kind, true)))));
            add.then(Commands.literal(kind.word).then(Commands.argument("players", EntityArgument.players())
                    .then(Commands.argument("value", IntegerArgumentType.integer(0, (int) PlayerMoney.MAX))
                            .executes(c -> change(c, kind, false)))));
        }
        dispatcher.register(root.then(get).then(set).then(add)
                .then(Commands.literal("pay").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("value", IntegerArgumentType.integer(1, (int) PlayerMoney.MAX))
                                .executes(CmdMoney::pay)))));
    }

    private static int getOwn(CommandContext<CommandSourceStack> context, Kind kind) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        long balance = kind.balance(PlayerMoney.of(player));
        reply(context, Component.translatable("command.money.get." + kind.word, balance, kind.symbol));
        return (int) balance;
    }

    private static int getOther(CommandContext<CommandSourceStack> context, Kind kind) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        long balance = kind.balance(PlayerMoney.of(player));
        reply(context, Component.translatable("command.money.get." + kind.word + ".player",
                player.getName().getString(), balance, kind.symbol));
        return (int) balance;
    }

    /** {@code set} (or {@code add}): the source hears the {@code .player} text, the player the plain one. */
    private static int change(CommandContext<CommandSourceStack> context, Kind kind, boolean set)
            throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "players");
        int value = IntegerArgumentType.getInteger(context, "value");
        String verb = set ? "set." : "add.";
        // Check every player first, so a refused add changes nobody.
        if (!set) {
            for (ServerPlayer player : players) {
                if (kind.balance(PlayerMoney.of(player)) + value > PlayerMoney.MAX) {
                    throw OVERFLOW.create(PlayerMoney.MAX);
                }
            }
        }
        for (ServerPlayer player : players) {
            PlayerMoney money = PlayerMoney.of(player);
            if (set) {
                kind.set(money, value);
            } else {
                kind.add(money, value);
            }
            long balance = kind.balance(money);
            Object[] args = set ? new Object[] {value, kind.symbol} : new Object[] {value, balance, kind.symbol};
            String key = "command.money." + verb + kind.word;
            if (player == context.getSource().getEntity()) {
                reply(context, Component.translatable(key, args));
            } else {
                Object[] named = new Object[args.length + 1];
                named[0] = player.getName().getString();
                System.arraycopy(args, 0, named, 1, args.length);
                reply(context, Component.translatable(key + ".player", named));
                player.sendSystemMessage(Component.translatable(key, args));
            }
        }
        return players.size();
    }

    /** The payer is charged the value plus the commission (not in creative); refused when the recipient would overflow. */
    private static int pay(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer payer = context.getSource().getPlayerOrException();
        ServerPlayer recipient = EntityArgument.getPlayer(context, "player");
        if (payer == recipient) {
            throw EntityArgument.ERROR_SELECTORS_NOT_ALLOWED.create();
        }
        long value = IntegerArgumentType.getInteger(context, "value");
        PlayerMoney from = PlayerMoney.of(payer);
        PlayerMoney to = PlayerMoney.of(recipient);
        long total = payer.isCreative() ? 0 : value + Math.max(value * COMMISSION_PERCENT / 100, 1);
        if (from.coins() < total) {
            throw SHORT.create(Component.translatable("command.money.not.balance.1", COMMISSION_PERCENT, total)
                    .append(" ")
                    .append(Component.translatable("command.money.get.money", from.coins(), COINS)));
        }
        if (!to.addCoins(value)) {
            throw OVERFLOW.create(PlayerMoney.MAX);
        }
        from.addCoins(-total);
        return (int) value;
    }

    private static void reply(CommandContext<CommandSourceStack> context, Component text) {
        context.getSource().sendSuccess(() -> text, false);
    }
}
