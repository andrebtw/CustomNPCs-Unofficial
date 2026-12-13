package noppes.npcs.items;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The state of a filled soulstone: the stored entity's data (without passengers), the data version that wrote it,
 * the entity type's translation key ({@code Name}), and an optional display name and extra tooltip text. The keys are
 * the 1.12.2 tag keys.
 */
public record SoulstoneData(CompoundTag entity, int dataVersion, String name, Optional<String> displayName,
        Optional<String> extraText) {

    public static final Codec<SoulstoneData> CODEC = RecordCodecBuilder.create(i -> i.group(
            CompoundTag.CODEC.fieldOf("Entity").forGetter(SoulstoneData::entity),
            Codec.INT.optionalFieldOf("DataVersion", 0).forGetter(SoulstoneData::dataVersion),
            Codec.STRING.fieldOf("Name").forGetter(SoulstoneData::name),
            Codec.STRING.optionalFieldOf("DisplayName").forGetter(SoulstoneData::displayName),
            Codec.STRING.optionalFieldOf("ExtraText").forGetter(SoulstoneData::extraText))
            .apply(i, SoulstoneData::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, SoulstoneData> STREAM_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(CODEC);
}
