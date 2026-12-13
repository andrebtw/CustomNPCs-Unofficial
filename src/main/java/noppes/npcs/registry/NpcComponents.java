package noppes.npcs.registry;

import net.minecraft.core.component.DataComponentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import noppes.npcs.items.ClonerSettings;
import noppes.npcs.items.PatherTarget;
import noppes.npcs.items.SoulstoneData;

/** Item data components (replace the 1.12.2 stack tags). Each is saved and synced to clients for tooltips. */
public final class NpcComponents {

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SoulstoneData>> SOULSTONE =
            NpcRegistries.DATA_COMPONENTS.registerComponentType("soulstone",
                    b -> b.persistent(SoulstoneData.CODEC).networkSynchronized(SoulstoneData.STREAM_CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ClonerSettings>> CLONER_SETTINGS =
            NpcRegistries.DATA_COMPONENTS.registerComponentType("cloner_settings",
                    b -> b.persistent(ClonerSettings.CODEC).networkSynchronized(ClonerSettings.STREAM_CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PatherTarget>> PATHER_TARGET =
            NpcRegistries.DATA_COMPONENTS.registerComponentType("pather_target",
                    b -> b.persistent(PatherTarget.CODEC).networkSynchronized(PatherTarget.STREAM_CODEC));

    private NpcComponents() {}

    /** Forces class loading so the holders are added before the registers are attached to the bus. */
    public static void init() {}
}
