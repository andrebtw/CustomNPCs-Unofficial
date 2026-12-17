package noppes.npcs.gametest;

import com.mojang.serialization.MapCodec;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.mail.MailOutbox;

/**
 * Test environment that replaces the server's {@code customnpcs_mail_outbox} with a fresh one for its batch and puts
 * the server's back at teardown, whatever the tests did. Its tests swap and expire the whole outbox, so they run
 * alone, and each does its work inside one tick.
 */
public record MailOutboxEnvironment() implements TestEnvironmentDefinition {

    public static final MapCodec<MailOutboxEnvironment> CODEC = MapCodec.unit(MailOutboxEnvironment::new);

    static final DeferredRegister<MapCodec<? extends TestEnvironmentDefinition>> TYPES =
            DeferredRegister.create(Registries.TEST_ENVIRONMENT_DEFINITION_TYPE, CustomNpcs.MODID);
    static {
        Supplier<MapCodec<MailOutboxEnvironment>> type = () -> CODEC;
        TYPES.register("fresh_mail_outbox", type);
    }

    /** The server's own outbox while the fresh one is in place. */
    @Nullable
    private static MailOutbox saved;

    @Override
    public void setup(ServerLevel level) {
        var server = level.getServer();
        saved = MailOutbox.get(server);
        server.overworld().getDataStorage().set(MailOutbox.TYPE, new MailOutbox());
    }

    @Override
    public void teardown(ServerLevel level) {
        if (saved != null) {
            level.getServer().overworld().getDataStorage().set(MailOutbox.TYPE, saved);
            saved = null;
        }
    }

    @Override
    public MapCodec<MailOutboxEnvironment> codec() {
        return CODEC;
    }
}
