package moonahmc.metacelestial.client;

import moonahmc.metacelestial.Content;
import net.minecraft.client.gui.Gui;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.event.entity.player.PlayerHeartTypeEvent;

/**
 * Your hearts while Metastellar Collapse is on you: pure black, each with a rim that runs from orange to white like the
 * bright side of a black hole's disk. Where the game's Wither turns hearts dark grey with a dark red rim, this is the
 * fight's own look, so you can tell at a glance which of the two is eating you.
 * <p>
 * The game keeps a list of heart kinds (red, poisoned, withered, frozen...). It gets one more, added the way NeoForge
 * offers: META-INF/enumextensions.json names the list, the new kind and {@link #TYPE} below, which holds the new kind's
 * pictures. They are in assets/metacelestial/textures/gui/sprites/hud/heart. A hardcore world shows the same four
 * (the game's hardcore hearts have a face drawn on them; these stay plain black).
 * <p>
 * This class is read while the game is still putting that list together, so what it holds must not need anything else
 * of the mod to be ready: its fields use nothing of the mod's other classes.
 */
public final class CollapseHearts {
	private static final ResourceLocation FULL = sprite("collapse_full"), FULL_BLINKING = sprite("collapse_full_blinking");
	private static final ResourceLocation HALF = sprite("collapse_half"), HALF_BLINKING = sprite("collapse_half_blinking");

	/** The new kind's pictures, in the order the game's own kinds give theirs: four for an ordinary world, four for hardcore. */
	public static final EnumProxy<Gui.HeartType> TYPE = new EnumProxy<>(Gui.HeartType.class,
			FULL, FULL_BLINKING, HALF, HALF_BLINKING, FULL, FULL_BLINKING, HALF, HALF_BLINKING);

	private CollapseHearts() {
	}

	private static ResourceLocation sprite(String name) {
		return ResourceLocation.fromNamespaceAndPath("metacelestial", "hud/heart/" + name);
	}

	/** The game asks which kind of heart to draw for a player: ours, whatever else they have, while the debuff is on them. */
	static void choose(PlayerHeartTypeEvent e) {
		if (e.getEntity().hasEffect(Content.COLLAPSE)) {
			e.setType(TYPE.getValue());
		}
	}
}
