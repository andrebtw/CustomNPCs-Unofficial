package noppes.npcs;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import noppes.npcs.dialog.DialogRegistry;
import noppes.npcs.gametest.NpcGameTests;
import noppes.npcs.network.NpcNetwork;
import noppes.npcs.quest.QuestRegistry;
import noppes.npcs.registry.NpcBlocks;
import noppes.npcs.registry.NpcComponents;
import noppes.npcs.registry.NpcEntities;
import noppes.npcs.registry.NpcAttachments;
import noppes.npcs.registry.NpcItems;
import noppes.npcs.registry.NpcRegistries;
import org.slf4j.Logger;

/**
 * Common entry point. Replaces the 1.12.2 {@code @Mod} class plus CommonProxy.
 * Client-only setup lives in {@link noppes.npcs.client.CustomNpcsClient}.
 */
@Mod(CustomNpcs.MODID)
public final class CustomNpcs {

    public static final String MODID = "customnpcs";
    public static final Logger LOGGER = LogUtils.getLogger();

    /** 1.12.2 {@code freezeNPCs}: while true, NPCs neither think nor take damage. Not saved; cleared on server start. */
    public static volatile boolean freezeNpcs = false;

    public CustomNpcs(IEventBus modBus, ModContainer container) {
        NpcEntities.init();
        NpcBlocks.init();
        NpcItems.init();
        NpcComponents.init();
        NpcAttachments.init();
        NpcRegistries.register(modBus);
        noppes.npcs.command.NpcNameArgument.register(modBus);
        modBus.addListener(NpcEntities::registerAttributes);
        if (GameTestHooks.isGametestEnabled()) {
            NpcGameTests.register(modBus);
        }
        modBus.addListener(NpcNetwork::register);
        modBus.addListener(noppes.npcs.world.NpcChunkTickets::register);
        modBus.addListener(this::commonSetup);

        NeoForge.EVENT_BUS.register(this);
        NeoForge.EVENT_BUS.addListener(noppes.npcs.entity.EntityCustomNpc::onUseTotem);
        NeoForge.EVENT_BUS.addListener(noppes.npcs.command.CommandNoppes::register);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) ->
                noppes.npcs.money.CmdMoney.register(e.getDispatcher()));
        // Lowest priority: a death another listener cancels (a totem, say) is no kill.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, noppes.npcs.quest.QuestEvents::onDeath);
        NeoForge.EVENT_BUS.addListener(noppes.npcs.quest.QuestEvents::onCraft);
        NeoForge.EVENT_BUS.addListener(noppes.npcs.items.ItemSoulstoneEmpty::onEntityInteract);
        NeoForge.EVENT_BUS.addListener(noppes.npcs.items.ItemTeleporter::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(noppes.npcs.quest.QuestEvents::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(noppes.npcs.quest.QuestEvents::onLogin);
        // Low priority: outbox mail is delivered after the 1.12.2 player import above (ruling P3).
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, noppes.npcs.mail.Mails::onLogin);
        NeoForge.EVENT_BUS.addListener(noppes.npcs.mail.Mails::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(noppes.npcs.mail.Mails::onSaveToFile);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) ->
                noppes.npcs.world.NpcChunkTickets.tick(e.getServer()));
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("Custom NPCs common setup ({})", MODID);
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        freezeNpcs = false; // not saved: a singleplayer session can open several worlds
        LOGGER.info("Custom NPCs: server starting");
        noppes.npcs.world.NpcChunkTickets.serverStarted(event.getServer());
        DialogRegistry.get(event.getServer());
        QuestRegistry.get(event.getServer());
        noppes.npcs.mail.Mails.expireOutbox(event.getServer());
        noppes.npcs.util.LegacyWorldImport.run(event.getServer());
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        noppes.npcs.world.NpcChunkTickets.serverStopped();
        DialogRegistry.unload(event.getServer());
        QuestRegistry.unload(event.getServer());
    }
}
