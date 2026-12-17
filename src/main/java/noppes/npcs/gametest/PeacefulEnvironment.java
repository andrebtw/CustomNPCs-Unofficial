package noppes.npcs.gametest;

import com.mojang.serialization.MapCodec;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;

/**
 * Test environment that sets the server's difficulty to peaceful for its batch and puts the server's own back at
 * teardown, whatever the tests did. Difficulty is server-wide, so its tests run alone.
 */
public record PeacefulEnvironment() implements TestEnvironmentDefinition {

    public static final MapCodec<PeacefulEnvironment> CODEC = MapCodec.unit(PeacefulEnvironment::new);

    static final DeferredRegister<MapCodec<? extends TestEnvironmentDefinition>> TYPES =
            DeferredRegister.create(Registries.TEST_ENVIRONMENT_DEFINITION_TYPE, CustomNpcs.MODID);
    static {
        Supplier<MapCodec<PeacefulEnvironment>> type = () -> CODEC;
        TYPES.register("peaceful", type);
    }

    /** The server's own difficulty while peaceful is in place. */
    @Nullable
    private static Difficulty saved;

    @Override
    public void setup(ServerLevel level) {
        saved = level.getServer().getWorldData().getDifficulty();
        level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
    }

    @Override
    public void teardown(ServerLevel level) {
        if (saved != null) {
            level.getServer().setDifficulty(saved, true);
            saved = null;
        }
    }

    @Override
    public MapCodec<PeacefulEnvironment> codec() {
        return CODEC;
    }
}
