package moonahmc.metacelestial.client;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Net;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.world.Arena;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Everything that only exists on a player's own computer: what the fight looks like. */
@Mod(value = Metacelestial.MOD_ID, dist = Dist.CLIENT)
public final class MetaClient {
	private static BlockEntityWithoutLevelRenderer items;

	public MetaClient(IEventBus modBus) {
		ClientConfig.load(FMLPaths.CONFIGDIR.get().resolve("metacelestial-client.json"));
		Net.clientHandler = ClientFight::handle;

		modBus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
			e.registerEntityRenderer(Content.WITHER.get(), Renderers.Wither::new);
			e.registerEntityRenderer(Content.ILLUSION.get(), Renderers.Illusion::new);
			e.registerEntityRenderer(Content.HALO.get(), Renderers.Halo::new);
			e.registerEntityRenderer(Content.EGG_RITUAL.get(), Renderers.Ritual::new);
			e.registerEntityRenderer(Content.SKULL.get(), Renderers.Skull::new);
			e.registerEntityRenderer(Content.MOTH.get(), Renderers.Moth::new);
			e.registerEntityRenderer(Content.CHERUB.get(), Renderers.Cherub::new);
			e.registerEntityRenderer(Content.DYING_STAR.get(), Renderers.Star::new);
			// these have no model: WorldFx draws them
			e.registerEntityRenderer(Content.TARGET.get(), NoopRenderer::new);
			e.registerEntityRenderer(Content.GEYSER.get(), NoopRenderer::new);
			e.registerEntityRenderer(Content.SINGULARITY.get(), NoopRenderer::new);
			e.registerEntityRenderer(Content.FALLEN_STAR.get(), NoopRenderer::new);
			e.registerEntityRenderer(Content.ANOMALY_FIELD.get(), NoopRenderer::new);
			e.registerBlockEntityRenderer(Content.EGG_BE.get(), Renderers.Egg::new);
			e.registerBlockEntityRenderer(Content.NUCLEO_BE.get(), Renderers.Nucleo::new);
		});
		modBus.addListener((RegisterDimensionSpecialEffectsEvent e) -> e.register(Metacelestial.id("the_drowned_heaven"), new DrownedSky()));
		modBus.addListener((RegisterGuiLayersEvent e) -> e.registerAboveAll(Metacelestial.id("fight"), Hud::render));
		modBus.addListener((RegisterClientReloadListenersEvent e) -> e.registerReloadListener((ResourceManagerReloadListener) manager -> {
			Draw.texturesReloaded();
			Remix.reload(manager);
		}));
		modBus.addListener(HoleShader::register);
		modBus.addListener(Bend::register);
		modBus.addListener((RegisterClientExtensionsEvent e) -> e.registerItem(new IClientItemExtensions() {
			@Override
			public BlockEntityWithoutLevelRenderer getCustomRenderer() {
				if (items == null) {
					items = new Renderers.Items();
				}
				return items;
			}
		}, Content.EGG_ITEM.get(), Content.NUCLEO_ITEM.get(), Content.ANOMALY.get()));

		NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
			Minecraft mc = Minecraft.getInstance();
			ClientFight.tick(mc);
			if (!mc.isPaused()) {
				SeaSteps.tick(mc);
			}
		});
		NeoForge.EVENT_BUS.addListener(CollapseHearts::choose);
		// leaving a server: its settings go with it
		NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) -> Metacelestial.synced = null);
		NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre e) -> {
			Minecraft mc = Minecraft.getInstance();
			HoleShader.paint(mc, e.getPartialTick().getGameTimeDeltaPartialTick(false));
		});
		NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null) {
				return;
			}
			float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
			if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
				// the sea floor goes in before the water, so the water is drawn over it
				if (Arena.is(mc.level)) {
					AbyssFloor.render(e.getPoseStack().last().pose(), e.getCamera(), partial);
				}
			} else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
				// and its lights after, on the water
				if (Arena.is(mc.level)) {
					AbyssFloor.renderSurface(e.getPoseStack().last().pose(), e.getCamera(), partial);
				}
				WorldFx.render(e.getPoseStack(), e.getCamera(), partial);
			} else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
				// everything is drawn, a shader pack's last pass included: now the light can be bent
				Bend.apply(e.getModelViewMatrix(), e.getProjectionMatrix());
			}
		});
		// /metabend <pull> [twist] [ripples]: hang a lens eight blocks in front of you, to see what a setting does
		NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e) -> e.getDispatcher().register(Commands.literal("metabend")
				.then(Commands.literal("off").executes(c -> tryLens(c.getSource(), false, 0, 0, 0)))
				.then(Commands.argument("pull", DoubleArgumentType.doubleArg(-0.9, 3))
						.executes(c -> tryLens(c.getSource(), true, DoubleArgumentType.getDouble(c, "pull"), 0, 0))
						.then(Commands.argument("twist", DoubleArgumentType.doubleArg(-6.3, 6.3))
								.executes(c -> tryLens(c.getSource(), true, DoubleArgumentType.getDouble(c, "pull"), DoubleArgumentType.getDouble(c, "twist"), 0))
								.then(Commands.argument("ripples", DoubleArgumentType.doubleArg(0, 0.3))
										.executes(c -> tryLens(c.getSource(), true, DoubleArgumentType.getDouble(c, "pull"),
												DoubleArgumentType.getDouble(c, "twist"), DoubleArgumentType.getDouble(c, "ripples"))))))));
	}

	private static int tryLens(CommandSourceStack source, boolean on, double pull, double twist, double ripples) {
		Minecraft mc = Minecraft.getInstance();
		if (!on || mc.player == null) {
			Bend.tryLens(null, 0, 0, 0);
			source.sendSuccess(() -> Component.literal("The lens is gone"), false);
			return 1;
		}
		Bend.tryLens(mc.player.getEyePosition().add(mc.player.getLookAngle().scale(8)), pull, twist, ripples);
		source.sendSuccess(() -> Component.literal(Bend.on() ? "A lens hangs eight blocks in front of where you stood. /metabend off takes it away"
				: "Light bending is off (lightBending in config/metacelestial-client.json)"), false);
		return 1;
	}
}
