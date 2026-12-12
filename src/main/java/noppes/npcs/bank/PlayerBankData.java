package noppes.npcs.bank;

import com.mojang.serialization.MapCodec;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.nbt.CompoundTag;

/**
 * What a player keeps in private banks, one {@link BankContents} per bank. A player data attachment
 * ({@code NpcAttachments.BANK_DATA}) under the 1.12.2 key {@code BankData: [<contents>]}, each entry the shape 1.12.2
 * wrote to {@code playerdata/<uuid>/banks/<id>.dat}.
 */
public final class PlayerBankData {

    public static final MapCodec<PlayerBankData> CODEC =
            CompoundTag.CODEC.listOf().optionalFieldOf("BankData", List.of()).xmap(entries -> {
                PlayerBankData data = new PlayerBankData();
                entries.forEach(e -> data.put(new BankContents(e)));
                return data;
            }, data -> data.contents.values().stream().map(BankContents::save).toList());

    private final Map<Integer, BankContents> contents = new TreeMap<>();

    /** The contents for a bank, created empty on first use. */
    public BankContents get(int bankId) {
        return contents.computeIfAbsent(bankId, BankContents::new);
    }

    /** True when the player holds no bank contents at all. */
    public boolean isEmpty() {
        return contents.isEmpty();
    }

    public Collection<BankContents> all() {
        return List.copyOf(contents.values());
    }

    /** Stores contents, replacing those of the same bank. */
    public void put(BankContents value) {
        contents.put(value.bankId(), value);
    }
}
