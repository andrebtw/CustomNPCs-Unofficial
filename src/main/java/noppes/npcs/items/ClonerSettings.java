package noppes.npcs.items;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What a mob cloner summons: a saved clone by tab and name ({@code serverClone}) or an embedded entity
 * ({@code entityNbt}, written at {@code dataVersion}). The keys are the 1.12.2 {@code Settings} keys.
 */
public record ClonerSettings(String name, int tab, boolean serverClone, Optional<CompoundTag> entityNbt,
        int dataVersion) {

    public static final Codec<ClonerSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("Name", "").forGetter(ClonerSettings::name),
            Codec.INT.optionalFieldOf("Tab", 0).forGetter(ClonerSettings::tab),
            Codec.BOOL.optionalFieldOf("isServerClone", false).forGetter(ClonerSettings::serverClone),
            CompoundTag.CODEC.optionalFieldOf("EntityNBT").forGetter(ClonerSettings::entityNbt),
            Codec.INT.optionalFieldOf("DataVersion", 0).forGetter(ClonerSettings::dataVersion))
            .apply(i, ClonerSettings::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClonerSettings> STREAM_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(CODEC);
}
