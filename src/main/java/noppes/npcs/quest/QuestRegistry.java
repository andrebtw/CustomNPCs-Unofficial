package noppes.npcs.quest;

import java.nio.file.Path;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import noppes.npcs.clone.LegacyCloneUpgrader;
import noppes.npcs.util.CategoryRegistry;

/** The quests of a {@code <root>/<category>/<id>.json} folder (1.12.2 {@code QuestController}). */
public final class QuestRegistry extends CategoryRegistry<Quest> {

    private static QuestRegistry current;
    private static MinecraftServer owner;

    public QuestRegistry(Path root) {
        super(root, "Quest");
    }

    /** The running server's registry at {@code <world>/customnpcs/quests}, loaded on first use. */
    public static synchronized QuestRegistry get(MinecraftServer server) {
        if (current == null || owner != server) {
            QuestRegistry registry = new QuestRegistry(server.getWorldPath(LevelResource.ROOT).resolve("customnpcs/quests"));
            registry.load(server.registryAccess());
            current = registry;
            owner = server;
        }
        return current;
    }

    /** Forgets the server's registry (on {@code ServerStoppedEvent}). */
    public static synchronized void unload(MinecraftServer server) {
        if (owner == server) {
            current = null;
            owner = null;
        }
    }

    /** The quest with this title ignoring case, lowest id first (1.12.2 {@code getQuestFromName}); null if none. */
    @Nullable
    public Quest byTitle(String title) {
        for (Quest quest : all()) {
            if (quest.title().equalsIgnoreCase(title)) {
                return quest;
            }
        }
        return null;
    }

    @Override
    protected Quest create(int id, String category, CompoundTag data) {
        return Quest.load(id, category, data);
    }

    @Override
    protected LegacyCloneUpgrader.Result upgrade(CompoundTag legacy, HolderLookup.Provider registries) {
        return StoryUpgrader.upgradeQuest(legacy, registries);
    }

    @Override
    protected int idOf(Quest quest) {
        return quest.id;
    }

    @Override
    protected String categoryOf(Quest quest) {
        return quest.category;
    }

    @Override
    protected CompoundTag saveOf(Quest quest) {
        return quest.save();
    }

    @Override
    protected List<String> loadWarnings(Quest quest) {
        return quest.loadWarnings();
    }
}
