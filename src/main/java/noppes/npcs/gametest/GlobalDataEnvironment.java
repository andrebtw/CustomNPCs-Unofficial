package noppes.npcs.gametest;

import com.mojang.serialization.MapCodec;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.world.GlobalData;

/**
 * Test environment that replaces the server's {@code customnpcs_global} with a fresh one for its batch and puts the
 * server's back at teardown, whatever the tests did. Its tests run alone, so no other test draws ids from the fresh
 * counter.
 */
public record GlobalDataEnvironment() implements TestEnvironmentDefinition {

    public static final MapCodec<GlobalDataEnvironment> CODEC = MapCodec.unit(GlobalDataEnvironment::new);

    static final DeferredRegister<MapCodec<? extends TestEnvironmentDefinition>> TYPES =
            DeferredRegister.create(Registries.TEST_ENVIRONMENT_DEFINITION_TYPE, CustomNpcs.MODID);
    static {
        Supplier<MapCodec<GlobalDataEnvironment>> type = () -> CODEC;
        TYPES.register("fresh_global_data", type);
    }

    /** The server's own data while the fresh one is in place. */
    @Nullable
    private static GlobalData saved;

    @Override
    public void setup(ServerLevel level) {
        var server = level.getServer();
        saved = GlobalData.get(server);
        server.overworld().getDataStorage().set(GlobalData.TYPE, new GlobalData());
    }

    @Override
    public void teardown(ServerLevel level) {
        if (saved != null) {
            level.getServer().overworld().getDataStorage().set(GlobalData.TYPE, saved);
            saved = null;
        }
    }

    @Override
    public MapCodec<GlobalDataEnvironment> codec() {
        return CODEC;
    }
}
