package noppes.npcs.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import java.util.Collection;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.synchronization.ArgumentTypeInfo;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.commands.synchronization.SingletonArgumentInfo;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;

/**
 * An NPC name: a quoted string, or one word up to the next space. Unlike Brigadier's {@code string()}
 * an unquoted word may hold any character, so {@code Bob%Smith} (the {@code %} spelling of a space)
 * parses. Registered as a command argument type so the command tree can be sent to clients.
 */
public final class NpcNameArgument implements ArgumentType<String> {

    private static final DeferredRegister<ArgumentTypeInfo<?, ?>> TYPES =
            DeferredRegister.create(Registries.COMMAND_ARGUMENT_TYPE, CustomNpcs.MODID);

    static {
        TYPES.register("npc_name", () -> ArgumentTypeInfos.registerByClass(NpcNameArgument.class,
                SingletonArgumentInfo.contextFree(NpcNameArgument::new)));
    }

    /** Registers the argument type; call once from the mod constructor. */
    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    public static NpcNameArgument npcName() {
        return new NpcNameArgument();
    }

    /** The name parsed for the argument called {@code name}. */
    public static String getName(CommandContext<CommandSourceStack> context, String name) {
        return context.getArgument(name, String.class);
    }

    @Override
    public String parse(StringReader reader) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (reader.canRead() && StringReader.isQuotedStringStart(reader.peek())) {
            return reader.readQuotedString();
        }
        int start = reader.getCursor();
        while (reader.canRead() && reader.peek() != ' ') {
            reader.skip();
        }
        return reader.getString().substring(start, reader.getCursor());
    }

    @Override
    public Collection<String> getExamples() {
        return List.of("Bob", "Bob%Smith", "\"Bob Smith\"");
    }
}
