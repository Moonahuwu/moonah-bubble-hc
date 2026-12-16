package moonahmc.saprocelestial.compat;

import moonahmc.saprocelestial.Content;
import moonahmc.saprocelestial.client.ClientFight;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * Jade (the "what am I looking at" tooltip), if it is installed. Its tooltip sits at the top of the screen, right
 * where the fight's bar is, so it is hidden for as long as the bar is up. The fight's own pieces never get one at all:
 * the boss's would show the entity's health, which isn't the fight's, and a Mirror copy's would give it away.
 *
 * Jade finds this class by its annotation and nothing else in the mod refers to it, so without Jade it is never
 * loaded. (Jade is only needed to compile: see build.gradle.)
 */
@WailaPlugin
public final class JadeCompat implements IWailaPlugin {
	@Override
	public void registerClient(IWailaClientRegistration jade) {
		jade.hideTarget(Content.WITHER.get());
		jade.hideTarget(Content.ILLUSION.get());
		jade.hideTarget(Content.SKULL.get());
		jade.hideTarget(Content.TARGET.get());
		jade.hideTarget(Content.HALO.get());
		jade.hideTarget(Content.GEYSER.get());
		jade.hideTarget(Content.SINGULARITY.get());
		jade.hideTarget(Content.EGG_RITUAL.get());
		jade.hideTarget(Content.FALLEN_STAR.get());
		jade.hideTarget(Content.ANOMALY_FIELD.get());
		jade.addRayTraceCallback((hit, accessor, original) -> ClientFight.barShowing() ? null : accessor);
	}
}
