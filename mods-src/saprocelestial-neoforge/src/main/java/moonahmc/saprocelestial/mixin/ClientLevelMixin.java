package moonahmc.saprocelestial.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import moonahmc.saprocelestial.Palette;
import moonahmc.saprocelestial.world.Arena;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The arena's clouds are vanilla clouds in a dim seraph blush (vanilla has no other way to colour them). */
@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
	@ModifyReturnValue(method = "getCloudColor", at = @At("RETURN"))
	private Vec3 saprocelestial$cloudColor(Vec3 original) {
		if (Arena.is((ClientLevel) (Object) this)) {
			return new Vec3(Palette.r(Palette.BLUSH) * 0.4, Palette.g(Palette.BLUSH) * 0.4, Palette.b(Palette.BLUSH) * 0.4);
		}
		return original;
	}
}
