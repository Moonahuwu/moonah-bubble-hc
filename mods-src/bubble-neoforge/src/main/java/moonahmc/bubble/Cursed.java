package moonahmc.bubble;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Cursed (bubble:cursed), the effect in the TUFF Witch's giant potion. While it lasts you can't attack and you can't use
 * items: no eating, drinking, shooting, blocking, throwing or placing. That's all it does. You can still move, break
 * blocks, and open doors and chests. The one item that still works is Dispel Magic, which takes the curse off.
 * <p>
 * The listeners run on both sides. Your own game knows you're cursed (effects are sent to whoever has them), so it
 * doesn't start eating or swinging on your screen only to be corrected by the server. Guns are stopped in GunSupply.
 */
public final class Cursed {
	/** Dark purple: the effect's particles, the potion and its splash. */
	public static final int COLOR = 0x5B2A86;

	private Cursed() {
	}

	/** The effect itself has nothing to do each tick; the listeners below do the work. */
	static final class Effect extends MobEffect {
		Effect() {
			super(MobEffectCategory.HARMFUL, COLOR);
		}
	}

	/** Is this one cursed right now? Works on both sides for your own player. */
	public static boolean is(LivingEntity e) {
		return e.hasEffect(ModContent.CURSED);
	}

	/** The one item a curse doesn't stop: Dispel Magic, the way out of it. */
	private static boolean stillWorks(ItemStack stack) {
		return stack.is(ModContent.DISPEL_MAGIC.get());
	}

	static void init() {
		var bus = NeoForge.EVENT_BUS;
		bus.addListener((AttackEntityEvent e) -> {
			if (is(e.getEntity())) {
				e.setCanceled(true);
				tell(e.getEntity());
			}
		});
		bus.addListener((PlayerInteractEvent.RightClickItem e) -> {
			if (is(e.getEntity()) && !stillWorks(e.getItemStack())) {
				e.setCanceled(true);
				tell(e.getEntity());
			}
		});
		// Doors, chests and buttons still work; the thing in your hand doesn't (no placing, no flint and steel)
		bus.addListener((PlayerInteractEvent.RightClickBlock e) -> {
			if (is(e.getEntity()) && !stillWorks(e.getItemStack())) {
				e.setUseItem(TriState.FALSE);
			}
		});
		// An item on a mob or another player (a lead, shears, a name tag). An empty hand still works.
		bus.addListener((PlayerInteractEvent.EntityInteract e) -> {
			if (!e.getItemStack().isEmpty() && !stillWorks(e.getItemStack()) && is(e.getEntity())) {
				e.setCanceled(true);
				tell(e.getEntity());
			}
		});
		bus.addListener((PlayerInteractEvent.EntityInteractSpecific e) -> {
			if (!e.getItemStack().isEmpty() && !stillWorks(e.getItemStack()) && is(e.getEntity())) {
				e.setCanceled(true);
			}
		});
		// Anything that starts using an item some other way
		bus.addListener((LivingEntityUseItemEvent.Start e) -> {
			if (e.getEntity() instanceof Player p && is(p)) {
				e.setCanceled(true);
			}
		});
		// Cursed in the middle of a bite, a drawn bow or a raised shield: it stops (the arrow isn't fired)
		bus.addListener((PlayerTickEvent.Post e) -> {
			Player p = e.getEntity();
			if (p.isUsingItem() && is(p)) {
				p.stopUsingItem();
			}
		});
	}

	/** Why nothing happened, for the action bar: "☠ Cursed for 6s: no weapons, no items". */
	public static Component notice(LivingEntity who) {
		MobEffectInstance e = who.getEffect(ModContent.CURSED);
		int secs = e == null || e.isInfiniteDuration() ? 0 : (e.getDuration() + 19) / 20;
		return Component.literal("☠ Cursed" + (secs > 0 ? " for " + secs + "s" : "") + ": no weapons, no items").withStyle(ChatFormatting.DARK_PURPLE);
	}

	/** Says it from the server, so it's said once (a swing the client stopped is said there: client/BubbleClient). */
	private static void tell(Player p) {
		if (p instanceof ServerPlayer sp) {
			sp.displayClientMessage(notice(sp), true);
		}
	}
}
