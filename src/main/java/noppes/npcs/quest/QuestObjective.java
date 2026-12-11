package noppes.npcs.quest;

import net.minecraft.nbt.CompoundTag;
import noppes.npcs.constants.EnumQuestTask;

/**
 * One task of a quest (1.12.2 {@code QuestObjective}). Keeps the task compound, so keys this class does not interpret
 * (compass data, minimap flags...) survive {@link #save()}. The item stays the raw {@code Item} compound.
 */
public final class QuestObjective {

    public static final int MAX_OBJECTIVES = 9;

    public final EnumQuestTask type;
    /** The position in the quest; renumbered by {@link Quest}. */
    public int index;
    public int maxProgress = 1;
    public int targetId;
    public String targetName = "";
    public boolean targetPart;
    public boolean targetTitle;
    /** AREAKILL range. */
    public int range = 10;
    /** The raw {@code Item} compound; empty when the task has no item. */
    public CompoundTag itemTag = new CompoundTag();
    public boolean leaveItem;
    public boolean ignoreDamage;
    public boolean ignoreNbt;
    /** {@code CompassData.DimensionID} (or {@code Dimension}). */
    public int dimension;

    private final CompoundTag task;

    public QuestObjective(EnumQuestTask type) {
        this(type, new CompoundTag());
    }

    QuestObjective(EnumQuestTask type, CompoundTag task) {
        this.type = type;
        this.task = task.copy();
        maxProgress = task.getIntOr("Progress", 1);
        targetId = task.getIntOr("TargetID", 0);
        targetName = task.getStringOr("TargetName", "");
        targetPart = task.getBooleanOr("TargetPart", false);
        targetTitle = task.getBooleanOr("TargetTitle", false);
        range = task.getIntOr("Range", 10);
        itemTag = task.getCompoundOrEmpty("Item").copy();
        leaveItem = task.getBooleanOr("LeaveItem", false);
        ignoreDamage = task.getBooleanOr("IgnoreDamage", false);
        ignoreNbt = task.getBooleanOr("IgnoreNBT", false);
        CompoundTag compass = task.getCompoundOrEmpty("CompassData");
        dimension = compass.contains("DimensionID") ? compass.getIntOr("DimensionID", 0) : compass.getIntOr("Dimension", 0);
        fix();
    }

    /** 1.12.2 {@code QuestInterface.fix}: progress at least 1, DIALOG and LOCATION need exactly 1, AREAKILL range. */
    void fix() {
        if (maxProgress <= 0) {
            maxProgress = 1;
        }
        if (type == EnumQuestTask.DIALOG || type == EnumQuestTask.LOCATION) {
            maxProgress = 1;
        }
        if (type == EnumQuestTask.AREAKILL) {
            if (range < 3) {
                range = 3;
            } else if (range > 32) {
                range = 24;
            }
        }
    }

    /** True when {@link #itemTag} names an item. */
    public boolean hasItem() {
        String id = itemTag.getStringOr("id", "");
        return !id.isEmpty() && !id.equals("minecraft:air");
    }

    /** The task compound with the edited fields written back. */
    CompoundTag save() {
        fix();
        CompoundTag out = task.copy();
        out.putInt("Type", type.ordinal());
        out.putInt("Progress", maxProgress);
        if (targetId > 0) {
            out.putInt("TargetID", targetId);
        } else {
            out.remove("TargetID");
        }
        if (targetName.isEmpty()) {
            out.remove("TargetName");
        } else {
            out.putString("TargetName", targetName);
            out.putBoolean("TargetPart", targetPart);
            out.putBoolean("TargetTitle", targetTitle);
        }
        if (type == EnumQuestTask.AREAKILL) {
            out.putInt("Range", range);
        }
        if (itemTag.isEmpty()) {
            out.remove("Item");
        } else {
            out.put("Item", itemTag.copy());
            out.putBoolean("LeaveItem", leaveItem);
            out.putBoolean("IgnoreDamage", ignoreDamage);
            out.putBoolean("IgnoreNBT", ignoreNbt);
        }
        CompoundTag compass = out.getCompoundOrEmpty("CompassData").copy();
        if (compass.contains("DimensionID")) {
            compass.putInt("DimensionID", dimension);
        } else if (dimension != 0 || compass.contains("Dimension")) {
            compass.putInt("Dimension", dimension);
        }
        if (!compass.isEmpty()) {
            out.put("CompassData", compass);
        }
        return out;
    }
}
