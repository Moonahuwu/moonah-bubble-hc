package moonahmc.bubble.client;

import moonahmc.bubble.Tuffium;
import net.minecraft.client.Minecraft;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import team.lodestar.lodestone.registry.common.particle.LodestoneParticleTypes;
import team.lodestar.lodestone.systems.particle.builder.WorldParticleBuilder;
import team.lodestar.lodestone.systems.particle.data.GenericParticleData;
import team.lodestar.lodestone.systems.particle.data.color.ColorParticleData;

import java.awt.Color;

/**
 * The Molten Core set bonus's look, drawn with Lodestone (only loaded when it's installed): glowing embers that drift
 * up off anyone in a full TUFFium set, orange cooling to deep red, a heat haze of faint wisps around their legs, and
 * now and then a spark. Lodestone's particles glow (additive), so they read as light, also with shader packs.
 */
final class MoltenFx {
	private static final Color HOT = new Color(255, 170, 60), WARM = new Color(255, 90, 24), DEEP = new Color(150, 14, 12);

	private MoltenFx() {
	}

	static void tick() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.isPaused()) {
			return;
		}
		for (Player p : mc.level.players()) {
			if (p.isInvisible() || p.isSpectator() || Tuffium.pieces(p) < 4 || p.distanceToSqr(mc.cameraEntity == null ? p : mc.cameraEntity) > 48 * 48) {
				continue;
			}
			boolean self = p == mc.player && mc.options.getCameraType().isFirstPerson();
			RandomSource r = p.getRandom();
			// embers rising off the armour
			for (int i = 0; i < (self ? 1 : 2); i++) {
				double a = r.nextDouble() * Math.PI * 2, rad = 0.35 + r.nextDouble() * 0.2;
				WorldParticleBuilder b = WorldParticleBuilder.create(LodestoneParticleTypes.WISP_PARTICLE)
						.setScaleData(GenericParticleData.create(0.12f + r.nextFloat() * 0.08f, 0f).build())
						.setColorData(ColorParticleData.create(HOT, DEEP).setCoefficient(1.4f).build())
						.setLifetime(18 + r.nextInt(14))
						.setMotion(0, 0.03 + r.nextDouble() * 0.03, 0)
						.enableNoClip();
				b.setTransparencyData(GenericParticleData.create(0.9f, 0f).build());
				b.spawn(mc.level, p.getX() + Math.cos(a) * rad, p.getY() + (self ? 0.1 : 0.2 + r.nextDouble() * 1.5), p.getZ() + Math.sin(a) * rad);
			}
			// heat haze round the legs
			if (r.nextInt(3) == 0) {
				double a = r.nextDouble() * Math.PI * 2;
				WorldParticleBuilder b = WorldParticleBuilder.create(LodestoneParticleTypes.WISP_PARTICLE)
						.setScaleData(GenericParticleData.create(0.5f, 0.8f).build())
						.setColorData(ColorParticleData.create(WARM, DEEP).build())
						.setLifetime(24)
						.setMotion(0, 0.01, 0)
						.enableNoClip();
				b.setTransparencyData(GenericParticleData.create(0.12f, 0f).build());
				b.spawn(mc.level, p.getX() + Math.cos(a) * 0.4, p.getY() + 0.3, p.getZ() + Math.sin(a) * 0.4);
			}
			// a spark now and then
			if (r.nextInt(12) == 0) {
				WorldParticleBuilder b = WorldParticleBuilder.create(LodestoneParticleTypes.SPARK_PARTICLE)
						.setScaleData(GenericParticleData.create(0.25f, 0f).build())
						.setColorData(ColorParticleData.create(HOT, WARM).build())
						.setLifetime(10)
						.setMotion((r.nextDouble() - 0.5) * 0.2, 0.15 + r.nextDouble() * 0.1, (r.nextDouble() - 0.5) * 0.2);
				b.spawn(mc.level, p.getX(), p.getY() + 1.0, p.getZ());
			}
		}
	}
}
