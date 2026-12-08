package noppes.npcs.gametest;

import com.mojang.serialization.MapCodec;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;

/**
 * Test environment whose teardown clears the server-wide NPC freeze flag. The framework tears an
 * environment down when its batch ends or the run stops, whatever the tests did, so a test that froze
 * the NPCs and then failed or timed out cannot leave them frozen for later batches.
 */
public record FreezeResetEnvironment() implements TestEnvironmentDefinition {

    public static final MapCodec<FreezeResetEnvironment> CODEC = MapCodec.unit(FreezeResetEnvironment::new);

    static final DeferredRegister<MapCodec<? extends TestEnvironmentDefinition>> TYPES =
            DeferredRegister.create(Registries.TEST_ENVIRONMENT_DEFINITION_TYPE, CustomNpcs.MODID);
    static {
        Supplier<MapCodec<FreezeResetEnvironment>> type = () -> CODEC;
        TYPES.register("freeze_reset", type);
    }

    @Override
    public void setup(ServerLevel level) {
        CustomNpcs.freezeNpcs = false;
    }

    @Override
    public void teardown(ServerLevel level) {
        CustomNpcs.freezeNpcs = false;
    }

    @Override
    public MapCodec<FreezeResetEnvironment> codec() {
        return CODEC;
    }
}
