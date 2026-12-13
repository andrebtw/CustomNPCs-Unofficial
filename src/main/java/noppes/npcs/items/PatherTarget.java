package noppes.npcs.items;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** The NPC a pather is editing: its UUID and the key of the level it stands in. */
public record PatherTarget(UUID npc, ResourceKey<Level> level) {

    public static final Codec<PatherTarget> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("npc").forGetter(PatherTarget::npc),
            Level.RESOURCE_KEY_CODEC.fieldOf("level").forGetter(PatherTarget::level))
            .apply(i, PatherTarget::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, PatherTarget> STREAM_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(CODEC);
}
