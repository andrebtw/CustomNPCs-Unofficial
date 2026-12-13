package noppes.npcs.availability;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;
import noppes.npcs.constants.EnumAvailabilityDialog;
import noppes.npcs.constants.EnumAvailabilityFaction;
import noppes.npcs.constants.EnumAvailabilityFactionType;
import noppes.npcs.constants.EnumAvailabilityMoney;
import noppes.npcs.constants.EnumAvailabilityPlayerName;
import noppes.npcs.constants.EnumAvailabilityQuest;
import noppes.npcs.constants.EnumAvailabilityRegion;
import noppes.npcs.constants.EnumAvailabilityScoreboard;
import noppes.npcs.constants.EnumAvailabilityStackData;
import noppes.npcs.constants.EnumAvailabilityStoredData;
import noppes.npcs.faction.Faction;
import noppes.npcs.faction.FactionRegistry;
import noppes.npcs.money.PlayerMoney;
import noppes.npcs.quest.PlayerQuestData;
import noppes.npcs.quest.PlayerQuests;
import noppes.npcs.quest.Quest;
import noppes.npcs.quest.QuestRegistry;
import noppes.npcs.registry.NpcAttachments;

/**
 * The 1.12.2 {@code Availability}: a set of conditions on a player, read from the keys a holder compound carries
 * ({@code AvailabilityDayTime}, {@code AvailabilityDialogs}, {@code AvailabilityQuests}, ...) and evaluated in the
 * 1.12.2 order. The holder compound is kept whole, so keys this class does not know survive {@link #save()}.
 *
 * <p>Deviations from 1.12.2 (all fixes, spec "Fixed 1.12.2 bugs"): a player name's type is read from its own entry,
 * the old {@code AvailabilityQuest[2-4]Id} keys fill the quests (not the dialogs), an out-of-range faction type wraps
 * on its own value, and a money condition's kind is read from {@code Type} (1.12.2 read it from the comparison key
 * {@code EqualsType}, so a stored donation condition came back as coins).
 *
 * <p>Two families have no system behind them yet: regions (a player is outside every region) and the script stored
 * data (every player has an empty store).
 */
public final class Availability {

    /** 1.12.2 {@code max}: entries kept per list for dialogs, quests, factions, scoreboards and regions. */
    static final int MAX = 10;

    record FactionCondition(EnumAvailabilityFactionType type, EnumAvailabilityFaction stance) {}

    record ScoreCondition(EnumAvailabilityScoreboard type, int value) {}

    record MoneyCondition(EnumAvailabilityScoreboard type, int value) {}

    record StoredCondition(String key, String value, EnumAvailabilityStoredData type) {}

    record StackCondition(EnumAvailabilityStackData type, boolean ignoreNbt, boolean ignoreDamage) {}

    private static final StackCondition NO_STACK = new StackCondition(EnumAvailabilityStackData.Always, false, false);

    private final CompoundTag held;

    int[] daytime = {0, 0};
    int minPlayerLevel;
    int health = 100;
    int healthType;
    boolean onlyGm;
    final Map<Integer, EnumAvailabilityDialog> dialogs = new TreeMap<>();
    final Map<Integer, EnumAvailabilityQuest> quests = new TreeMap<>();
    final Map<Integer, FactionCondition> factions = new TreeMap<>();
    final Map<String, ScoreCondition> scoreboards = new TreeMap<>();
    final Map<String, EnumAvailabilityPlayerName> playerNames = new TreeMap<>();
    final Map<EnumAvailabilityMoney, MoneyCondition> moneys = new EnumMap<>(EnumAvailabilityMoney.class);
    final Map<Integer, EnumAvailabilityRegion> regions = new TreeMap<>();
    final List<StoredCondition> storedData = new ArrayList<>();
    final StackCondition[] stackConditions = new StackCondition[9];
    /** {@code NpcMiscInv}: the stack each slot compares against, as the item compound (empty: no item). */
    final CompoundTag[] stackTags = new CompoundTag[9];

    private boolean hasOptions;

    private Availability(CompoundTag holder) {
        this.held = holder.copy();
    }

    /** Reads the conditions out of {@code holder} (which is copied). A compound with no keys has no options. */
    public static Availability load(CompoundTag holder) {
        Availability a = new Availability(holder);
        a.read(a.held);
        a.hasOptions = a.computeHasOptions();
        return a;
    }

    /** The holder compound as it was loaded, unknown keys included. */
    public CompoundTag save() {
        return held.copy();
    }

    /** False when nothing restricts anyone, so {@link #isAvailable} is always true. */
    public boolean hasOptions() {
        return hasOptions;
    }

    // ---- reading ----

    private static int wrap(int value, int length) {
        return (int) (Math.abs((long) value) % length);
    }

    private static <E extends Enum<E>> E pick(E[] values, int raw) {
        return values[wrap(raw, values.length)];
    }

    private static boolean isList(CompoundTag c, String key) {
        return c.get(key) instanceof ListTag;
    }

    private static boolean isInt(CompoundTag c, String key) {
        return c.get(key) instanceof IntTag;
    }

    private static List<CompoundTag> entries(CompoundTag c, String key, int cap) {
        List<CompoundTag> out = new ArrayList<>();
        if (c.get(key) instanceof ListTag list) {
            int n = 0;
            for (Tag t : list) {
                if (n++ >= cap) {
                    break;
                }
                if (t instanceof CompoundTag e) {
                    out.add(e);
                }
            }
        }
        return out;
    }

    private void read(CompoundTag c) {
        minPlayerLevel = c.getIntOr("AvailabilityMinPlayerLevel", 0);

        if (c.get("AvailabilityDayTime") instanceof IntArrayTag times) {
            int[] t = times.getAsIntArray();
            daytime = t.length >= 2 ? new int[] {t[0], t[1]} : new int[] {0, 0};
        } else {
            // 1.12.2 EnumDayTime: Always, Night, Day.
            switch (wrap(c.getIntOr("AvailabilityDayTime", 0), 3)) {
                case 1 -> daytime = new int[] {18, 6};
                case 2 -> daytime = new int[] {6, 18};
                default -> daytime = new int[] {0, 0};
            }
        }

        if (isList(c, "AvailabilityDialogs")) {
            for (CompoundTag e : entries(c, "AvailabilityDialogs", MAX)) {
                dialogs.put(e.getIntOr("ID", 0), pick(EnumAvailabilityDialog.values(), e.getIntOr("Availability", 0)));
            }
        } else if (isInt(c, "AvailabilityDialogId")) {
            for (int i = 0; i < 4; i++) {
                String key = i == 0 ? "" : String.valueOf(i + 1);
                int id = c.getIntOr("AvailabilityDialog" + key + "Id", 0);
                if (id > 0) {
                    dialogs.put(id, pick(EnumAvailabilityDialog.values(), c.getIntOr("AvailabilityDialog" + key, 0)));
                }
            }
        }

        if (isList(c, "AvailabilityQuests")) {
            for (CompoundTag e : entries(c, "AvailabilityQuests", MAX)) {
                quests.put(e.getIntOr("ID", 0), pick(EnumAvailabilityQuest.values(), e.getIntOr("Availability", 0)));
            }
        } else if (isInt(c, "AvailabilityQuestId")) {
            for (int i = 0; i < 4; i++) {
                String key = i == 0 ? "" : String.valueOf(i + 1);
                int id = c.getIntOr("AvailabilityQuest" + key + "Id", 0);
                if (id > 0) {
                    quests.put(id, pick(EnumAvailabilityQuest.values(), c.getIntOr("AvailabilityQuest" + key, 0)));
                }
            }
        }

        if (isList(c, "AvailabilityFactions")) {
            for (CompoundTag e : entries(c, "AvailabilityFactions", MAX)) {
                factions.put(e.getIntOr("ID", 0), new FactionCondition(
                        pick(EnumAvailabilityFactionType.values(), e.getIntOr("Availability", 0)),
                        pick(EnumAvailabilityFaction.values(), e.getIntOr("Stance", 0))));
            }
        } else if (isInt(c, "AvailabilityFactionId")) {
            for (int i = 0; i < 2; i++) {
                String key = i == 0 ? "" : "2";
                int id = c.getIntOr("AvailabilityFaction" + key + "Id", 0);
                if (id > 0) {
                    factions.put(id, new FactionCondition(
                            pick(EnumAvailabilityFactionType.values(), c.getIntOr("AvailabilityFaction" + key, 0)),
                            pick(EnumAvailabilityFaction.values(), c.getIntOr("AvailabilityFaction" + key + "Stance", 0))));
                }
            }
        }

        if (isList(c, "AvailabilityScoreboards")) {
            for (CompoundTag e : entries(c, "AvailabilityScoreboards", MAX)) {
                scoreboards.put(e.getStringOr("Objective", ""), new ScoreCondition(
                        pick(EnumAvailabilityScoreboard.values(), e.getIntOr("Availability", 0)), e.getIntOr("Value", 0)));
            }
        } else if (c.get("AvailabilityScoreboardObjective") instanceof StringTag) {
            for (int i = 0; i < 2; i++) {
                String key = i == 0 ? "" : "2";
                String objective = c.getStringOr("AvailabilityScoreboard" + key + "Objective", "");
                if (!objective.isEmpty()) {
                    scoreboards.put(objective, new ScoreCondition(
                            pick(EnumAvailabilityScoreboard.values(), c.getIntOr("AvailabilityScoreboardType" + key, 0)),
                            c.getIntOr("AvailabilityScoreboard" + key + "Value", 0)));
                }
            }
        }

        for (CompoundTag e : entries(c, "AvailabilityPlayerNames", Integer.MAX_VALUE)) {
            playerNames.put(e.getStringOr("Name", ""), pick(EnumAvailabilityPlayerName.values(), e.getIntOr("Availability", 0)));
        }

        for (CompoundTag e : entries(c, "AvailabilityStoredData", Integer.MAX_VALUE)) {
            String key = e.getStringOr("Key", "");
            String value = e.getStringOr("Value", "");
            EnumAvailabilityStoredData type;
            if (e.get("Has") instanceof net.minecraft.nbt.ByteTag) {
                type = e.getBooleanOr("Has", false) ? EnumAvailabilityStoredData.ONLY : EnumAvailabilityStoredData.EXCEPT;
            } else {
                type = pick(EnumAvailabilityStoredData.values(), e.getIntOr("Type", 0));
            }
            StoredCondition sd = new StoredCondition(key, value, type);
            int at = -1;
            for (int i = 0; i < storedData.size(); i++) {
                if (storedData.get(i).key().equals(key)) {
                    at = i;
                }
            }
            if (at >= 0) {
                storedData.set(at, sd);
            } else {
                storedData.add(sd);
            }
        }

        for (CompoundTag e : entries(c, "AvailabilityMoneys", Integer.MAX_VALUE)) {
            moneys.put(pick(EnumAvailabilityMoney.values(), e.getIntOr("Type", 0)), new MoneyCondition(
                    pick(EnumAvailabilityScoreboard.values(), e.getIntOr("EqualsType", 0)), e.getIntOr("Value", 0)));
        }

        if (isInt(c, "AvailabilityHealth")) {
            health = Math.max(0, Math.min(100, c.getIntOr("AvailabilityHealth", 100)));
            healthType = wrap(c.getIntOr("AvailabilityHealthType", 0), 3);
        }

        onlyGm = c.getBooleanOr("OnlyGM", false);

        for (CompoundTag e : entries(c, "AvailabilityRegions", MAX)) {
            regions.put(e.getIntOr("ID", 0), pick(EnumAvailabilityRegion.values(), e.getIntOr("Availability", 0)));
        }

        for (int i = 0; i < 9; i++) {
            stackConditions[i] = NO_STACK;
            stackTags[i] = new CompoundTag();
        }
        for (CompoundTag e : entries(c, "NpcMiscInv", Integer.MAX_VALUE)) {
            int slot = e.getIntOr("Slot", -1);
            if (slot >= 0 && slot < 9) {
                CompoundTag item = e.copy();
                item.remove("Slot");
                stackTags[slot] = item;
            }
        }
        if (c.get("AvailabilityMiscInv") instanceof ListTag list) {
            int i = 0;
            for (Tag t : list) {
                if (i >= 9) {
                    break;
                }
                if (t instanceof CompoundTag e) {
                    stackConditions[i] = new StackCondition(
                            EnumAvailabilityStackData.values()[Math.max(0, Math.min(e.getIntOr("type", 0),
                                    EnumAvailabilityStackData.values().length - 1))],
                            e.getBooleanOr("ignoreNBT", false), e.getBooleanOr("ignoreDamage", false));
                }
                i++;
            }
        }
    }

    private boolean hasWindow() {
        return daytime[0] >= 0 && daytime[0] <= 23 && daytime[1] >= 0 && daytime[1] <= 23 && daytime[0] != daytime[1];
    }

    private boolean computeHasOptions() {
        if (dialogs.values().stream().anyMatch(v -> v != EnumAvailabilityDialog.Always)
                || quests.values().stream().anyMatch(v -> v != EnumAvailabilityQuest.Always)
                || factions.values().stream().anyMatch(v -> v.type() != EnumAvailabilityFactionType.Always)
                || scoreboards.keySet().stream().anyMatch(k -> !k.isEmpty())
                || !playerNames.isEmpty() || !storedData.isEmpty() || !moneys.isEmpty()
                || healthType != 0 || hasWindow() || minPlayerLevel > 0 || onlyGm) {
            return true;
        }
        for (CompoundTag tag : stackTags) {
            if (!tag.isEmpty()) {
                return true;
            }
        }
        // No region exists yet, so every listed region counts: a player is outside all of them.
        return regions.values().stream().anyMatch(v -> v != EnumAvailabilityRegion.Always);
    }

    // ---- evaluation ----

    /** 1.12.2 hour of the day: day time 0 is 6:00. */
    public static int hourOf(long dayTime) {
        return (int) ((dayTime + 30000L) % 24000L) / 1000;
    }

    /** A window {@code start..end} inclusive; one with {@code start > end} wraps over midnight. */
    public static boolean inWindow(int start, int end, int hour) {
        return start < end ? hour >= start && hour <= end : hour >= start || hour <= end;
    }

    /** True when the player meets every condition (always true when there are none). */
    public boolean isAvailable(ServerPlayer player) {
        if (!hasOptions) {
            return true;
        }
        if (hasWindow() && !inWindow(daytime[0], daytime[1], hourOf(player.level().getDayTime()))) {
            return false;
        }
        for (Map.Entry<Integer, EnumAvailabilityDialog> e : dialogs.entrySet()) {
            if (!dialogAvailable(e.getKey(), e.getValue(), player)) {
                return false;
            }
        }
        for (Map.Entry<Integer, EnumAvailabilityQuest> e : quests.entrySet()) {
            if (!questAvailable(e.getKey(), e.getValue(), player)) {
                return false;
            }
        }
        for (Map.Entry<Integer, FactionCondition> e : factions.entrySet()) {
            if (!factionAvailable(e.getKey(), e.getValue(), player)) {
                return false;
            }
        }
        for (Map.Entry<String, ScoreCondition> e : scoreboards.entrySet()) {
            if (!scoreboardAvailable(player, e.getKey(), e.getValue())) {
                return false;
            }
        }
        for (StoredCondition sd : storedData) {
            if (!storedDataAvailable(sd)) {
                return false;
            }
        }
        for (Map.Entry<EnumAvailabilityMoney, MoneyCondition> e : moneys.entrySet()) {
            if (!moneyAvailable(player, e.getKey(), e.getValue())) {
                return false;
            }
        }
        for (int slot = 0; slot < 9; slot++) {
            if (!stackAvailable(player, stackConditions[slot], stackTags[slot])) {
                return false;
            }
        }
        for (EnumAvailabilityRegion type : regions.values()) {
            // No region is ported: the player is outside it.
            if (type == EnumAvailabilityRegion.InSide) {
                return false;
            }
        }
        if (!playerNamesAvailable(player)) {
            return false;
        }
        if (healthType != 0) {
            int percent = (int) (player.getHealth() / player.getMaxHealth() * 100);
            if ((healthType == 1 && percent < health) || (healthType == 2 && percent > health)) {
                return false;
            }
        }
        if (onlyGm && !player.isCreative()) {
            return false;
        }
        return player.experienceLevel >= minPlayerLevel;
    }

    private static boolean dialogAvailable(int id, EnumAvailabilityDialog type, ServerPlayer p) {
        if (type == EnumAvailabilityDialog.Always) {
            return true;
        }
        boolean read = p.getData(NpcAttachments.DIALOG_DATA).has(id);
        return type == EnumAvailabilityDialog.After ? read : !read;
    }

    private static boolean questAvailable(int id, EnumAvailabilityQuest type, ServerPlayer p) {
        if (type == EnumAvailabilityQuest.Always) {
            return true;
        }
        PlayerQuestData data = p.getData(NpcAttachments.QUEST_DATA);
        Quest quest = type == EnumAvailabilityQuest.Completed || type == EnumAvailabilityQuest.CanStart
                ? QuestRegistry.get(p.level().getServer()).get(id) : null;
        return switch (type) {
            case After -> data.isFinished(id);
            case Before -> !data.isFinished(id);
            case Active -> data.active().containsKey(id);
            case NotActive -> !data.active().containsKey(id);
            case Completed -> quest != null && PlayerQuests.isComplete(p, quest);
            case CanStart -> quest != null && PlayerQuests.canAccept(data, quest,
                    p.level().getServer().overworld().getGameTime(), System.currentTimeMillis());
            default -> true;
        };
    }

    private static boolean factionAvailable(int id, FactionCondition c, ServerPlayer p) {
        if (c.type() == EnumAvailabilityFactionType.Always) {
            return true;
        }
        Faction faction = FactionRegistry.get(p.level().getServer()).get(id);
        if (faction == null) {
            return true;
        }
        int points = p.getData(NpcAttachments.FACTION_POINTS).get(faction);
        EnumAvailabilityFaction current = EnumAvailabilityFaction.Neutral;
        if (faction.isAggressiveAt(points)) {
            current = EnumAvailabilityFaction.Hostile;
        }
        if (faction.isFriendlyAt(points)) {
            current = EnumAvailabilityFaction.Friendly;
        }
        return c.type() == EnumAvailabilityFactionType.Is ? c.stance() == current : c.stance() != current;
    }

    /** Reads the score without creating one: no score (or no objective) fails. */
    private static boolean scoreboardAvailable(ServerPlayer p, String objectiveName, ScoreCondition c) {
        if (objectiveName.isEmpty()) {
            return true;
        }
        Scoreboard scoreboard = p.level().getServer().getScoreboard();
        Objective objective = scoreboard.getObjective(objectiveName);
        if (objective == null) {
            return false;
        }
        ReadOnlyScoreInfo info = scoreboard.getPlayerScoreInfo(p, objective);
        if (info == null) {
            return false;
        }
        int score = info.value();
        return switch (c.type()) {
            case EQUAL -> score == c.value();
            case BIGGER -> score > c.value();
            case SMALLER -> score < c.value();
        };
    }

    /** The script player store (stage 5) does not exist: every player has none of the keys. */
    private static boolean storedDataAvailable(StoredCondition sd) {
        return sd.type() == EnumAvailabilityStoredData.EXCEPT;
    }

    private static boolean moneyAvailable(ServerPlayer p, EnumAvailabilityMoney kind, MoneyCondition c) {
        PlayerMoney money = PlayerMoney.of(p);
        long value = kind == EnumAvailabilityMoney.DONAT ? money.donat() : money.coins();
        return switch (c.type()) {
            case SMALLER -> value <= c.value();
            case BIGGER -> value >= c.value();
            case EQUAL -> value == c.value();
        };
    }

    private static boolean stackAvailable(ServerPlayer p, StackCondition c, CompoundTag wantTag) {
        if (c.type() == EnumAvailabilityStackData.Always) {
            return true;
        }
        ItemStack want = wantTag.isEmpty() ? ItemStack.EMPTY
                : ItemStack.CODEC.parse(p.level().registryAccess().createSerializationContext(NbtOps.INSTANCE), wantTag)
                        .result().orElse(ItemStack.EMPTY);
        boolean found = false;
        for (int i = 0; i < p.getInventory().getContainerSize() && !found; i++) {
            found = PlayerQuests.compareItems(want, p.getInventory().getItem(i), c.ignoreDamage(), c.ignoreNbt());
        }
        return c.type() == EnumAvailabilityStackData.Contains ? found : !found;
    }

    /** 1.12.2: the first listed name that is the player's decides an {@code Except}; an {@code Only} list needs a hit. */
    private boolean playerNamesAvailable(ServerPlayer p) {
        String own = p.getName().getString();
        boolean hasOnly = false;
        boolean excluded = false;
        for (Map.Entry<String, EnumAvailabilityPlayerName> e : playerNames.entrySet()) {
            boolean me = own.equals(e.getKey());
            if (e.getValue() == EnumAvailabilityPlayerName.Only) {
                hasOnly = !me;
            } else if (me) {
                excluded = true;
            }
            if (me) {
                break;
            }
        }
        return !excluded && !hasOnly;
    }
}
