package noppes.npcs.dialog;

import java.nio.file.Path;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import noppes.npcs.clone.LegacyCloneUpgrader;
import noppes.npcs.quest.StoryUpgrader;
import noppes.npcs.util.CategoryRegistry;

/** The dialogs of a {@code <root>/<category>/<id>.json} folder (1.12.2 {@code DialogController}). */
public final class DialogRegistry extends CategoryRegistry<Dialog> {

    private static DialogRegistry current;
    private static MinecraftServer owner;

    public DialogRegistry(Path root) {
        super(root, "Dialog");
    }

    /** The running server's registry at {@code <world>/customnpcs/dialogs}, loaded on first use. */
    public static synchronized DialogRegistry get(MinecraftServer server) {
        if (current == null || owner != server) {
            DialogRegistry registry = new DialogRegistry(server.getWorldPath(LevelResource.ROOT).resolve("customnpcs/dialogs"));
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

    @Override
    protected Dialog create(int id, String category, CompoundTag data) {
        return Dialog.load(id, category, data);
    }

    @Override
    protected LegacyCloneUpgrader.Result upgrade(CompoundTag legacy, HolderLookup.Provider registries) {
        return StoryUpgrader.upgradeDialog(legacy, registries);
    }

    @Override
    protected int idOf(Dialog dialog) {
        return dialog.id;
    }

    @Override
    protected String categoryOf(Dialog dialog) {
        return dialog.category;
    }

    @Override
    protected CompoundTag saveOf(Dialog dialog) {
        return dialog.save();
    }
}
