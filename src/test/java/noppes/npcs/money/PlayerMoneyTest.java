package noppes.npcs.money;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.DataResult;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

class PlayerMoneyTest {

    @Test
    void codec_reads_1122_game_data() {
        CompoundTag game = new CompoundTag();
        game.putLong("Money", 150L);
        game.putLong("Donat", 7L);
        game.putByte("IsOP", (byte) 1);
        game.put("MarketData", new net.minecraft.nbt.ListTag());
        CompoundTag root = new CompoundTag();
        root.put("GameData", game);

        PlayerMoney money = PlayerMoney.CODEC.decode(NbtOps.INSTANCE, NbtOps.INSTANCE.getMap(root).getOrThrow())
                .getOrThrow();
        assertEquals(150L, money.coins());
        assertEquals(7L, money.donat());

        CompoundTag out = new CompoundTag();
        DataResult<?> encoded = PlayerMoney.CODEC.encode(money, NbtOps.INSTANCE, NbtOps.INSTANCE.mapBuilder())
                .build(out);
        Tag written = (Tag) encoded.getOrThrow();
        CompoundTag gameOut = ((CompoundTag) written).getCompoundOrEmpty("GameData");
        assertEquals(java.util.Set.of("Money", "Donat"), gameOut.keySet());
        assertEquals(150L, gameOut.getLongOr("Money", -1L));
        assertEquals(7L, gameOut.getLongOr("Donat", -1L));
    }

    @Test
    void add_refuses_out_of_range() {
        PlayerMoney money = new PlayerMoney();
        money.setCoins(10);
        assertFalse(money.addCoins(-11));
        assertEquals(10, money.coins());
        money.setCoins(PlayerMoney.MAX - 1);
        assertFalse(money.addCoins(2));
        assertEquals(PlayerMoney.MAX - 1, money.coins());
        money.setCoins(10);
        assertTrue(money.addCoins(-10));
        assertEquals(0, money.coins());
        assertFalse(money.addDonat(-1));
        assertTrue(money.addDonat(PlayerMoney.MAX));
        assertFalse(money.addDonat(1));
    }

    @Test
    void set_clamps() {
        PlayerMoney money = new PlayerMoney();
        money.setDonat(Long.MAX_VALUE);
        assertEquals(PlayerMoney.MAX, money.donat());
        money.setCoins(-5);
        assertEquals(0, money.coins());
        assertTrue(!money.isEmpty());
        money.setDonat(0);
        assertTrue(money.isEmpty());
    }
}
