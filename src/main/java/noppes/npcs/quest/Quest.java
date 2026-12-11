package noppes.npcs.quest;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.function.IntPredicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import noppes.npcs.constants.EnumQuestCompletion;
import noppes.npcs.constants.EnumQuestRepeat;
import noppes.npcs.constants.EnumQuestTask;
import noppes.npcs.constants.EnumRewardType;

/**
 * A quest file (1.12.2 {@code Quest}). Keeps the whole file compound; {@link #save()} writes the edited fields back
 * into a copy, so every key this class does not interpret (mail, icon, texture, completer NPC, texts...) survives.
 * Items stay raw 1.12.2 compounds here; the registry upgrades them.
 */
public final class Quest {

    /** A faction points reward ({@code FactionOptions} entry). */
    public record FactionReward(int factionId, int points, boolean decrease) {}

    public final int id;
    public final String category;
    private final CompoundTag file;
    private final List<String> warnings = new ArrayList<>();
    private String title;
    private String text;
    private String completeText;
    private String command;
    private int nextQuestId;
    private int rewardExp;
    private EnumQuestCompletion completion;
    private EnumQuestRepeat repeat;
    private EnumRewardType rewardType;
    private int rewardMoney;
    private int rewardDonat;
    private int level;
    private int step;
    private boolean showProgressInChat;
    private int[] forgetDialogues;
    private int[] forgetQuests;
    private final List<FactionReward> factionPoints = new ArrayList<>();
    private final List<QuestObjective> objectives = new ArrayList<>();
    private final List<CompoundTag> rewards = new ArrayList<>();

    private Quest(int id, String category, CompoundTag file) {
        this.id = id;
        this.category = category;
        this.file = file.copy();
        title = file.getStringOr("Title", "");
        text = file.getStringOr("Text", "");
        completeText = file.getStringOr("CompleteText", "");
        command = file.getStringOr("QuestCommand", "");
        nextQuestId = file.getIntOr("NextQuestId", 0);
        rewardExp = file.getIntOr("RewardExp", 0);
        completion = enumAt(EnumQuestCompletion.values(), file, "QuestCompletion");
        repeat = enumAt(EnumQuestRepeat.values(), file, "QuestRepeat");
        rewardType = enumAt(EnumRewardType.values(), file, "RewardType");
        rewardMoney = file.getIntOr("RewardMoney", 0);
        rewardDonat = file.getIntOr("RewardDonat", 0);
        level = file.getIntOr("QuestLevel", 0);
        step = normalizeStep(file.getIntOr("Step", 0));
        showProgressInChat = file.getBooleanOr("ShowProgressInChat", true);
        forgetDialogues = file.getIntArray("ForgetDialogues").orElseGet(() -> new int[0]);
        forgetQuests = file.getIntArray("ForgetQuests").orElseGet(() -> new int[0]);
        loadFactionPoints(file.getCompoundOrEmpty("QuestFactionPoints"));
        loadRewards();
        loadObjectives();
    }

    public static Quest load(int id, String category, CompoundTag file) {
        return new Quest(id, category, file);
    }

    private <E extends Enum<E>> E enumAt(E[] values, CompoundTag tag, String key) {
        int ordinal = tag.getIntOr(key, 0);
        if (ordinal < 0 || ordinal >= values.length) {
            warnings.add(key + ": unknown value " + ordinal + ", using " + values[0]);
            return values[0];
        }
        return values[ordinal];
    }

    private static int normalizeStep(int value) {
        return Math.abs(value % 3);
    }

    private void loadFactionPoints(CompoundTag tag) {
        if (tag.getList("FactionOptions").isEmpty()) { // OLD
            for (int n = 1; n <= 2; n++) {
                int faction = tag.getIntOr("OptionFactions" + n, 0);
                if (faction > 0) {
                    factionPoints.add(new FactionReward(faction, tag.getIntOr("OptionFaction" + n + "Points", 0),
                            tag.getBooleanOr("DecreaseFaction" + n + "Points", false)));
                }
            }
            return;
        }
        for (Tag t : tag.getListOrEmpty("FactionOptions")) {
            if (t instanceof CompoundTag c) {
                factionPoints.add(new FactionReward(c.getIntOr("FactionID", -1), c.getIntOr("Points", 100),
                        c.getBooleanOr("IsDecrease", false)));
            }
        }
    }

    private void loadRewards() {
        if (file.get("Rewards") instanceof CompoundTag old) { // OLD: an inventory of plain items
            for (Tag t : old.getListOrEmpty("NpcMiscInv")) {
                if (t instanceof CompoundTag stack) {
                    // "Count" as 1.12.2 wrote it, "count" once the registry has upgraded the item
                    int count = Math.max(1, stack.getIntOr("count", stack.getIntOr("Count", 1)));
                    CompoundTag item = stack.copy();
                    item.remove("Slot");
                    CompoundTag drop = new CompoundTag();
                    drop.put("Item", item);
                    drop.putDouble("Chance", 100.0d);
                    drop.putDouble("DamageToItem", 1.0d);
                    drop.putInt("LootMode", 0);
                    drop.putBoolean("TiedToLevel", false);
                    drop.put("Availability", new CompoundTag());
                    drop.put("Amount", new IntArrayTag(new int[] {count, count}));
                    drop.putInt("Slot", rewards.size());
                    rewards.add(drop);
                }
            }
            return;
        }
        for (Tag t : file.getListOrEmpty("Rewards")) {
            if (t instanceof CompoundTag c) {
                rewards.add(c.copy());
            }
        }
    }

    private void loadObjectives() {
        List<QuestObjective> loaded = file.getList("Tasks").isPresent() ? loadTasks() : loadOldTasks();
        if (loaded.size() > QuestObjective.MAX_OBJECTIVES) {
            warnings.add("only the first " + QuestObjective.MAX_OBJECTIVES + " of " + loaded.size()
                    + " objectives are kept");
            loaded = loaded.subList(0, QuestObjective.MAX_OBJECTIVES);
        }
        objectives.addAll(loaded);
        renumber();
    }

    private List<QuestObjective> loadTasks() {
        List<QuestObjective> out = new ArrayList<>();
        ListTag tasks = file.getListOrEmpty("Tasks");
        for (int i = 0; i < tasks.size(); i++) {
            if (!(tasks.get(i) instanceof CompoundTag t)) {
                warnings.add("objective " + (i + 1) + ": not a compound, dropped");
                continue;
            }
            int type = t.getIntOr("Type", 0);
            EnumQuestTask[] types = EnumQuestTask.values();
            if (type < 0 || type >= types.length) {
                warnings.add("objective " + (i + 1) + ": unknown type " + type + ", dropped");
                continue;
            }
            out.add(new QuestObjective(types[type], t));
        }
        return out;
    }

    /** The pre-{@code Tasks} formats, selected by {@code Type} (1.12.2 {@code QuestInterface.load}). */
    private List<QuestObjective> loadOldTasks() {
        List<QuestObjective> out = new ArrayList<>();
        int type = file.getIntOr("Type", 0);
        if (type == 0) {
            for (Tag t : file.getCompoundOrEmpty("Items").getListOrEmpty("NpcMiscInv")) {
                if (t instanceof CompoundTag stack) {
                    CompoundTag item = stack.copy();
                    item.remove("Slot");
                    CompoundTag task = new CompoundTag();
                    task.put("Item", item);
                    task.putBoolean("LeaveItem", file.getBooleanOr("LeaveItems", false));
                    task.putBoolean("IgnoreDamage", file.getBooleanOr("IgnoreDamage", false));
                    task.putBoolean("IgnoreNBT", file.getBooleanOr("IgnoreNBT", false));
                    out.add(new QuestObjective(EnumQuestTask.ITEM, task));
                }
            }
        } else if (type == 1) {
            // NBTTags.getIntegerIntegerMap writes {Slot, Integer}; {Slot, Value} is accepted too.
            TreeMap<Integer, Integer> dialogs = new TreeMap<>();
            for (Tag t : file.getListOrEmpty("QuestDialogs")) {
                if (t instanceof CompoundTag c) {
                    dialogs.put(c.getIntOr("Slot", 0), c.getIntOr("Integer", c.getIntOr("Value", 0)));
                }
            }
            for (int dialogId : dialogs.values()) {
                CompoundTag task = new CompoundTag();
                task.putInt("TargetID", dialogId);
                out.add(new QuestObjective(EnumQuestTask.DIALOG, task));
            }
        } else if (type == 2 || type == 4) {
            for (var e : stringIntegerMap("QuestDialogs").entrySet()) {
                out.add(namedObjective(EnumQuestTask.values()[type], e.getKey(), e.getValue()));
            }
        } else if (type == 3) {
            for (String key : new String[] {"QuestLocation", "QuestLocation2", "QuestLocation3"}) {
                if (file.get(key) instanceof StringTag) {
                    out.add(namedObjective(EnumQuestTask.LOCATION, file.getStringOr(key, ""), 1));
                }
            }
        } else {
            for (var e : stringIntegerMap("QuestManual").entrySet()) {
                out.add(namedObjective(EnumQuestTask.MANUAL, e.getKey(), e.getValue()));
            }
        }
        return out;
    }

    private TreeMap<String, Integer> stringIntegerMap(String key) {
        TreeMap<String, Integer> map = new TreeMap<>();
        for (Tag t : file.getListOrEmpty(key)) {
            if (t instanceof CompoundTag c) {
                map.put(c.getStringOr("Slot", ""), c.getIntOr("Value", 0));
            }
        }
        return map;
    }

    private static QuestObjective namedObjective(EnumQuestTask type, String name, int progress) {
        CompoundTag task = new CompoundTag();
        task.putString("TargetName", name);
        task.putInt("Progress", progress);
        return new QuestObjective(type, task);
    }

    private void renumber() {
        for (int i = 0; i < objectives.size(); i++) {
            objectives.get(i).index = i;
        }
    }

    /** Human-readable notes about data dropped or corrected on load. */
    public List<String> loadWarnings() {
        return warnings;
    }

    public String title() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String text() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public String completeText() {
        return completeText;
    }

    public void setCompleteText(String completeText) {
        this.completeText = completeText;
    }

    public String command() {
        return command;
    }

    public void setCommand(String command) {
        this.command = command;
    }

    /** The quest given on completion, or -1 (0 when the file has no key, as 1.12.2 read it). */
    public int nextQuestId() {
        return nextQuestId;
    }

    public void setNextQuestId(int nextQuestId) {
        this.nextQuestId = nextQuestId;
    }

    public int rewardExp() {
        return rewardExp;
    }

    public void setRewardExp(int rewardExp) {
        this.rewardExp = rewardExp;
    }

    public EnumQuestCompletion completion() {
        return completion;
    }

    public void setCompletion(EnumQuestCompletion completion) {
        this.completion = completion;
    }

    public EnumQuestRepeat repeat() {
        return repeat;
    }

    public void setRepeat(EnumQuestRepeat repeat) {
        this.repeat = repeat;
    }

    public EnumRewardType rewardType() {
        return rewardType;
    }

    public void setRewardType(EnumRewardType rewardType) {
        this.rewardType = rewardType;
    }

    public int rewardMoney() {
        return rewardMoney;
    }

    public void setRewardMoney(int rewardMoney) {
        this.rewardMoney = rewardMoney;
    }

    public int rewardDonat() {
        return rewardDonat;
    }

    public void setRewardDonat(int rewardDonat) {
        this.rewardDonat = rewardDonat;
    }

    /** {@code QuestLevel}. */
    public int level() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    /** 1.12.2 {@code ShowProgressInChat}: whether kill and craft progress lines are sent; true when absent. */
    public boolean showProgressInChat() {
        return showProgressInChat;
    }

    public void setShowProgressInChat(boolean show) {
        showProgressInChat = show;
    }

    /** 0..2; the absolute value of the file's value modulo 3. */
    public int step() {
        return step;
    }

    public void setStep(int step) {
        this.step = normalizeStep(step);
    }

    public int[] forgetDialogues() {
        return forgetDialogues;
    }

    public void setForgetDialogues(int[] ids) {
        forgetDialogues = ids.clone();
    }

    public int[] forgetQuests() {
        return forgetQuests;
    }

    public void setForgetQuests(int[] ids) {
        forgetQuests = ids.clone();
    }

    /** The faction points rewards; edit it directly. */
    public List<FactionReward> questFactionPoints() {
        return factionPoints;
    }

    /** The objectives in order; edit it directly (indexes are renumbered on save). */
    public List<QuestObjective> objectives() {
        return objectives;
    }

    /** The {@code Rewards} list as {@code DropSet} compounds; edit it directly. */
    public List<CompoundTag> rewardTags() {
        return rewards;
    }

    /** 1.12.2 {@code isSetUp}: has objectives, ITEM/CRAFT objectives have an item, DIALOG targets exist. */
    public boolean isSetUp(IntPredicate dialogExists) {
        if (objectives.isEmpty()) {
            return false;
        }
        for (QuestObjective o : objectives) {
            if ((o.type == EnumQuestTask.ITEM || o.type == EnumQuestTask.CRAFT) && !o.hasItem()) {
                return false;
            }
            if (o.type == EnumQuestTask.DIALOG && !dialogExists.test(o.targetId)) {
                return false;
            }
        }
        return true;
    }

    /** The file compound with the edited fields written back; the id is the file name, so no {@code Id} key. */
    public CompoundTag save() {
        CompoundTag out = file.copy();
        out.remove("Id");
        out.putString("Title", title);
        out.putString("Text", text);
        out.putString("CompleteText", completeText);
        out.putString("QuestCommand", command);
        out.putInt("NextQuestId", nextQuestId);
        out.putInt("RewardExp", rewardExp);
        out.putInt("QuestCompletion", completion.ordinal());
        out.putInt("QuestRepeat", repeat.ordinal());
        out.putInt("RewardType", rewardType.ordinal());
        out.putInt("RewardMoney", rewardMoney);
        out.putInt("RewardDonat", rewardDonat);
        out.putInt("QuestLevel", level);
        out.putInt("Step", step);
        out.putBoolean("ShowProgressInChat", showProgressInChat);
        out.putIntArray("ForgetDialogues", forgetDialogues.clone());
        out.putIntArray("ForgetQuests", forgetQuests.clone());

        CompoundTag faction = out.getCompoundOrEmpty("QuestFactionPoints").copy();
        for (int n = 1; n <= 2; n++) {
            faction.remove("OptionFactions" + n);
            faction.remove("OptionFaction" + n + "Points");
            faction.remove("DecreaseFaction" + n + "Points");
        }
        ListTag factions = new ListTag();
        for (FactionReward r : factionPoints) {
            CompoundTag c = new CompoundTag();
            c.putInt("FactionID", r.factionId());
            c.putBoolean("IsDecrease", r.decrease());
            c.putInt("Points", r.points());
            factions.add(c);
        }
        faction.put("FactionOptions", factions);
        out.put("QuestFactionPoints", faction);

        if (file.getList("Tasks").isEmpty()) { // converted from an old format: drop its keys
            for (String old : new String[] {"Type", "QuestDialogs", "QuestManual", "QuestLocation", "QuestLocation2",
                    "QuestLocation3", "Items", "LeaveItems", "IgnoreDamage", "IgnoreNBT"}) {
                out.remove(old);
            }
        }
        renumber();
        ListTag tasks = new ListTag();
        for (QuestObjective o : objectives) {
            tasks.add(o.save());
        }
        out.put("Tasks", tasks);

        ListTag drops = new ListTag();
        for (int i = 0; i < rewards.size(); i++) {
            CompoundTag drop = rewards.get(i).copy();
            drop.putInt("Slot", i);
            drops.add(drop);
        }
        out.put("Rewards", drops);
        return out;
    }
}
