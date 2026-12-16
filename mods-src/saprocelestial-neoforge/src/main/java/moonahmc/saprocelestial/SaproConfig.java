package moonahmc.saprocelestial;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Every tuning number of the fight, stored in config/saprocelestial.json (made with these defaults on first start).
 * Times are in seconds, distances in blocks, "Pct" values are percent.
 */
public final class SaproConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	// ---- the boss
	/** Health for one player. */
	public double bossBaseHealth = 3000;
	/** Extra health, as a share of the base, for each player after the first. Worked out again whenever someone comes or goes. */
	public double bossPartyScaling = 0.8;
	/** Nobody this close for bossLeashSeconds: it heals back to the start of the phase and the phase's mechanic starts over. */
	public double bossLeashRadius = 128;
	public int bossLeashSeconds = 10;
	/** Everything the boss does to players is multiplied by this. */
	public double damageScale = 1.0;
	/** The least a hit does, whatever your maximum health (half hearts). */
	public double damageFloor = 4;

	// ---- bone particles and what they make
	public double boneParticleDropChance = 0.40;
	public int boneParticleLifetimeSeconds = 25;
	/** Blocks per second, upward. */
	public double boneParticleDriftSpeed = 0.4;
	public double nucleoagglomerateRadius = 14;
	public int nucleoagglomerateSeconds = 40;
	public double anomalyRadius = 5;
	public int anomalySeconds = 10;

	// ---- the Horizon Veil (phase 7)
	public double veilRadius = 8;
	/** A hit from further away than this counts as ranged. */
	public double veilRangedDistance = 5;
	/** The Veil implodes when it has swallowed this share of the phase's health. */
	public double veilOverloadPct = 25;
	public double veilBankDecayPerSecond = 0.10;

	// ---- halo geysers
	public int geyserCount = 6;
	public double geyserLaunchHeight = 40;
	public int geyserCooldownSeconds = 8;

	// ---- the Nova
	public int novaMeterSeconds = 90;
	public int novaChargeSeconds = 6;
	public double novaRadius = 200;
	/** Damage, as a share of the boss's health, that cancels a charging Nova. */
	public double novaStaggerThresholdPct = 8;

	// ---- phases
	public int phase2ScrambleSeconds = 20;
	public double phase3FacetWindowSeconds = 2;
	public double phase3FacetWindowSoloSeconds = 6;
	public double phase5HaloOrbitMin = 80;
	public double phase5HaloOrbitMax = 130;
	/** Blocks per second. */
	public double phase5HaloSpeed = 10;
	public double phase5HaloBurstSpeed = 16;
	public int phase5AnchorSeconds = 8;
	public int phase5AnchorSoloSeconds = 12;
	public int phase6SpinInterval = 25;

	// ---- fallen stars
	public boolean reviveEnabled = true;
	public int reviveWindowSeconds = 20;

	// ---- the portal
	/** Nobody goes in for this long: the overworld singularity closes and gives the egg back. */
	public int portalIdleSeconds = 300;
	/** Everyone dead or gone for this long: the fight is lost. */
	public int wipeSeconds = 30;

	public static SaproConfig load(Path path) {
		SaproConfig config = new SaproConfig();
		if (Files.exists(path)) {
			try {
				SaproConfig read = GSON.fromJson(Files.readString(path), SaproConfig.class);
				if (read != null) {
					config = read;
				}
			} catch (Exception e) {
				Saprocelestial.LOG.warn("config/saprocelestial.json could not be read, using defaults: {}", e.toString());
			}
		}
		config.clamp();
		config.save(path);
		return config;
	}

	private static double in(double v, double min, double max, double fallback) {
		return Double.isNaN(v) ? fallback : Math.max(min, Math.min(max, v));
	}

	public void clamp() {
		bossBaseHealth = in(bossBaseHealth, 20, 10_000_000, 3000);
		bossPartyScaling = in(bossPartyScaling, 0, 10, 0.8);
		bossLeashRadius = in(bossLeashRadius, 32, 1000, 128);
		bossLeashSeconds = Math.max(2, Math.min(600, bossLeashSeconds));
		damageScale = in(damageScale, 0, 100, 1);
		damageFloor = in(damageFloor, 0, 1000, 4);
		boneParticleDropChance = in(boneParticleDropChance, 0, 1, 0.4);
		boneParticleLifetimeSeconds = Math.max(3, Math.min(600, boneParticleLifetimeSeconds));
		boneParticleDriftSpeed = in(boneParticleDriftSpeed, 0, 5, 0.4);
		nucleoagglomerateRadius = in(nucleoagglomerateRadius, 1, 64, 14);
		nucleoagglomerateSeconds = Math.max(1, Math.min(600, nucleoagglomerateSeconds));
		anomalyRadius = in(anomalyRadius, 1, 64, 5);
		anomalySeconds = Math.max(1, Math.min(600, anomalySeconds));
		veilRadius = in(veilRadius, 2, 64, 8);
		veilRangedDistance = in(veilRangedDistance, 0, 64, 5);
		veilOverloadPct = in(veilOverloadPct, 1, 100, 25);
		veilBankDecayPerSecond = in(veilBankDecayPerSecond, 0, 1, 0.1);
		geyserCount = Math.max(0, Math.min(16, geyserCount));
		geyserLaunchHeight = in(geyserLaunchHeight, 5, 120, 40);
		geyserCooldownSeconds = Math.max(0, Math.min(120, geyserCooldownSeconds));
		novaMeterSeconds = Math.max(10, Math.min(3600, novaMeterSeconds));
		novaChargeSeconds = Math.max(2, Math.min(30, novaChargeSeconds));
		novaRadius = in(novaRadius, 16, 1000, 200);
		novaStaggerThresholdPct = in(novaStaggerThresholdPct, 0.1, 100, 8);
		phase2ScrambleSeconds = Math.max(5, Math.min(600, phase2ScrambleSeconds));
		phase3FacetWindowSeconds = in(phase3FacetWindowSeconds, 0.25, 60, 2);
		phase3FacetWindowSoloSeconds = in(phase3FacetWindowSoloSeconds, 0.25, 60, 6);
		phase5HaloOrbitMin = in(phase5HaloOrbitMin, 16, 400, 80);
		phase5HaloOrbitMax = in(phase5HaloOrbitMax, phase5HaloOrbitMin, 400, 130);
		phase5HaloSpeed = in(phase5HaloSpeed, 1, 60, 10);
		phase5HaloBurstSpeed = in(phase5HaloBurstSpeed, phase5HaloSpeed, 60, 16);
		phase5AnchorSeconds = Math.max(1, Math.min(120, phase5AnchorSeconds));
		phase5AnchorSoloSeconds = Math.max(1, Math.min(120, phase5AnchorSoloSeconds));
		phase6SpinInterval = Math.max(8, Math.min(600, phase6SpinInterval));
		reviveWindowSeconds = Math.max(3, Math.min(600, reviveWindowSeconds));
		portalIdleSeconds = Math.max(10, Math.min(36000, portalIdleSeconds));
		wipeSeconds = Math.max(5, Math.min(3600, wipeSeconds));
	}

	public void save(Path path) {
		try {
			Files.createDirectories(path.getParent());
			Files.writeString(path, GSON.toJson(this));
		} catch (IOException e) {
			Saprocelestial.LOG.error("Could not save config/saprocelestial.json", e);
		}
	}
}
