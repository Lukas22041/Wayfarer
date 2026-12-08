package wayfarer.entities.waystar.encounter;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.impl.campaign.enc.BaseEPEncounterCreator;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.bases.LuddicPathBaseIntel;
import com.fs.starfarer.api.impl.campaign.intel.bases.PirateBaseIntel;
import com.fs.starfarer.api.util.Misc;

/**
 * BaseEPEncounterCreator's base and ruins proximity helpers, copied (0.98.5a-RC9) with a reach of 10 light-years, the
 * cryosleeper range. They hide vanilla's static helpers of the same name, so the copied creators call these
 * unchanged. Core proximity is vanilla's (15 light-years).
 */
public class WaystarBaseEPEncounterCreator extends BaseEPEncounterCreator {
	// Wayfarer: 20000 units, 10 light-years (vanilla 16000)
	public static float PATHER_AMBUSH_MAX_RANGE = 20000f;
	public static float PIRATE_AMBUSH_MAX_RANGE = 20000f;
	public static float RUINS_MAX_RANGE = 20000f;


	public static float getLuddicPathBaseProximityFactor(LuddicPathBaseIntel base, Vector2f locInHyper) {
		if (base == null) return 0f;
		float dist = Misc.getDistance(base.getEntity().getLocationInHyperspace(), locInHyper);
		if (dist < PATHER_AMBUSH_RANGE_FOR_FULL_PROXIMITY_FACTOR) {
			return 1f;
		}
		float f = 1f - (dist - PATHER_AMBUSH_RANGE_FOR_FULL_PROXIMITY_FACTOR) / (PATHER_AMBUSH_MAX_RANGE - PATHER_AMBUSH_RANGE_FOR_FULL_PROXIMITY_FACTOR);
		if (f < 0f) f = 0f;
		if (f > 1f) f = 1f;
		return f;

	}
	public static LuddicPathBaseIntel getClosestLuddicPathBase(Vector2f locInHyper) {
		return getClosestLuddicPathBase(locInHyper, true);
	}
	public static LuddicPathBaseIntel getClosestLuddicPathBase(Vector2f locInHyper, boolean onlyInProximity) {
		LuddicPathBaseIntel closest = null;
		float minDist = Float.MAX_VALUE;
		for (IntelInfoPlugin p : Global.getSector().getIntelManager().getIntel(LuddicPathBaseIntel.class)) {
			LuddicPathBaseIntel intel = (LuddicPathBaseIntel) p;
			if (intel.getEntity() == null || !intel.getEntity().isAlive()) continue;
			float dist = Misc.getDistance(intel.getEntity().getLocationInHyperspace(), locInHyper);
			if (onlyInProximity && dist > PATHER_AMBUSH_MAX_RANGE) continue;
			if (dist < minDist) {
				minDist = dist;
				closest = intel;
			}
		}
		return closest;
	}

	public static float getPirateBaseProximityFactor(PirateBaseIntel base, Vector2f locInHyper) {
		if (base == null) return 0f;
		float dist = Misc.getDistance(base.getEntity().getLocationInHyperspace(), locInHyper);
		if (dist < PIRATE_AMBUSH_RANGE_FOR_FULL_PROXIMITY_FACTOR) {
			return 1f;
		}
		float f = 1f - (dist - PIRATE_AMBUSH_RANGE_FOR_FULL_PROXIMITY_FACTOR) / (PIRATE_AMBUSH_MAX_RANGE - PIRATE_AMBUSH_RANGE_FOR_FULL_PROXIMITY_FACTOR);
		if (f < 0f) f = 0f;
		if (f > 1f) f = 1f;
		return f;

	}
	public static PirateBaseIntel getClosestPirateBase(Vector2f locInHyper) {
		return getClosestPirateBase(locInHyper, true);
	}
	public static PirateBaseIntel getClosestPirateBase(Vector2f locInHyper, boolean onlyInProximity) {
		PirateBaseIntel closest = null;
		float minDist = Float.MAX_VALUE;
		for (IntelInfoPlugin p : Global.getSector().getIntelManager().getIntel(PirateBaseIntel.class)) {
			PirateBaseIntel intel = (PirateBaseIntel) p;
			if (intel.getEntity() == null || !intel.getEntity().isAlive()) continue;
			float dist = Misc.getDistance(intel.getEntity().getLocationInHyperspace(), locInHyper);
			if (onlyInProximity && dist > PIRATE_AMBUSH_MAX_RANGE) continue;
			if (dist < minDist) {
				minDist = dist;
				closest = intel;
			}
		}
		return closest;
	}

	public static float getRuinsProximityFactor(StarSystemAPI system, Vector2f locInHyper) {
		if (system == null) return 0f;
		float dist = Misc.getDistance(system.getLocation(), locInHyper);
		if (dist < RUINS_RANGE_FOR_FULL_PROXIMITY_FACTOR) {
			return 1f;
		}
		float f = 1f - (dist - RUINS_RANGE_FOR_FULL_PROXIMITY_FACTOR) / (RUINS_MAX_RANGE - RUINS_RANGE_FOR_FULL_PROXIMITY_FACTOR);
		if (f < 0f) f = 0f;
		if (f > 1f) f = 1f;
		return f;
	}


	public static StarSystemAPI getClosestSystemWithRuins(Vector2f locInHyper) {
		return getClosestSystemWithRuins(locInHyper, true);
	}
	public static StarSystemAPI getClosestSystemWithRuins(Vector2f locInHyper, boolean onlyInProximity) {
		StarSystemAPI closest = null;
		float minDist = Float.MAX_VALUE;
		for (StarSystemAPI curr : Global.getSector().getStarSystems()) {
			if (curr.hasTag(Tags.THEME_RUINS_MAIN)) {
				float dist = Misc.getDistance(curr.getLocation(), locInHyper);
				if (onlyInProximity && dist > RUINS_MAX_RANGE) continue;
				if (dist < minDist) {
					minDist = dist;
					closest = curr;
				}
			}
		}
		return closest;
	}
}
