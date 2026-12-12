package noppes.npcs.money;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.level.ServerPlayer;
import noppes.npcs.registry.NpcAttachments;

/**
 * A player's coins and donations, the money part of 1.12.2 {@code PlayerGameData}. Stored as a player data
 * attachment ({@code NpcAttachments.PLAYER_MONEY}) under the 1.12.2 key {@code GameData: {Money, Donat}}; the other
 * {@code GameData} keys (1.12.2 market data, op flag) are ignored. Balances stay in {@code 0..MAX}: a change that
 * would leave the range is refused, never clamped.
 */
public final class PlayerMoney {

    public static final long MAX = Integer.MAX_VALUE;

    private record Data(long money, long donat) {
        static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.optionalFieldOf("Money", 0L).forGetter(Data::money),
                Codec.LONG.optionalFieldOf("Donat", 0L).forGetter(Data::donat)).apply(i, Data::new));
    }

    public static final MapCodec<PlayerMoney> CODEC = Data.CODEC.fieldOf("GameData")
            .xmap(d -> {
                PlayerMoney m = new PlayerMoney();
                m.setCoins(d.money());
                m.setDonat(d.donat());
                return m;
            }, m -> new Data(m.coins, m.donat));

    private long coins;
    private long donat;

    public static PlayerMoney of(ServerPlayer player) {
        return player.getData(NpcAttachments.PLAYER_MONEY);
    }

    public long coins() {
        return coins;
    }

    public long donat() {
        return donat;
    }

    /** Adds a signed amount; false (and unchanged) when the result leaves {@code 0..MAX}. */
    public boolean addCoins(long delta) {
        long total = coins + delta;
        if (total < 0 || total > MAX) {
            return false;
        }
        coins = total;
        return true;
    }

    /** As {@link #addCoins} for donations. */
    public boolean addDonat(long delta) {
        long total = donat + delta;
        if (total < 0 || total > MAX) {
            return false;
        }
        donat = total;
        return true;
    }

    /** Sets the coins, clamped into {@code 0..MAX} (commands and import). */
    public void setCoins(long value) {
        coins = clamp(value);
    }

    /** Sets the donations, clamped into {@code 0..MAX}. */
    public void setDonat(long value) {
        donat = clamp(value);
    }

    public boolean isEmpty() {
        return coins == 0 && donat == 0;
    }

    private static long clamp(long value) {
        return Math.max(0, Math.min(MAX, value));
    }
}
