package wayfarer.entities.waystar.encounter;

import java.util.Random;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.enc.EncounterManager;
import com.fs.starfarer.api.impl.campaign.enc.EncounterPoint;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
import com.fs.starfarer.api.impl.campaign.missions.hub.MissionFleetAutoDespawn;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RuinsFleetRouteManager;
import com.fs.starfarer.api.impl.campaign.procgen.themes.ScavengerPiracyScript;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/** Copy of vanilla's SlipstreamScavengerEPEC (0.98.5a-RC9), changes are marked with "Wayfarer:". */
public class WaystarScavengerEPEC extends WaystarBaseEPEncounterCreator {

	@Override
	public void createEncounter(EncounterManager manager, EncounterPoint point) {
		Random random = manager.getRandom();
		boolean pirate = random.nextBoolean();
		pirate = true; // seems like legit scavengers wouldn't spend too much time waiting in ambush

		WeightedRandomPicker<String> picker = new WeightedRandomPicker<String>(random);
		picker.add(FleetTypes.SCAVENGER_SMALL, 5f);
		picker.add(FleetTypes.SCAVENGER_MEDIUM, 15f);
		picker.add(FleetTypes.SCAVENGER_LARGE, 10f);
		String type = picker.pick();

		CampaignFleetAPI fleet = RuinsFleetRouteManager.createScavenger(type, point.getLocInHyper(),
																		null, null, pirate, random);

		if (fleet != null) {
			point.where.addEntity(fleet);
			fleet.setLocation(point.loc.x, point.loc.y);
			// Wayfarer: orbits or circles the waystar (vanilla: ORBIT_AGGRESSIVE on a token within 1000 units of the point)
			SectorEntityToken e = (SectorEntityToken) point.custom;
			WaystarEncounters.addCampAssignment(fleet, e, 30f * random.nextFloat(), "waiting", random);
			fleet.removeScriptsOfClass(MissionFleetAutoDespawn.class);
			fleet.addScript(new MissionFleetAutoDespawn(null, fleet));
			fleet.addScript(new ScavengerPiracyScript(fleet));
		}
	}

	public float getFrequencyForPoint(EncounterManager manager, EncounterPoint point) {
		// Wayfarer: waystar points (vanilla: slipstream points)
		if (!WaystarEncounters.EP_TYPE.equals(point.type)) return 0f;

		float f = getProximityFactor(point.getLocInHyper());
		if (f > 0) {
			f = 0.25f + 0.75f * f;
		}
		return 10f * f;
	}


	public static float getProximityFactor(Vector2f locInHyper) {
		StarSystemAPI ruins = getClosestSystemWithRuins(locInHyper);
		float f = getRuinsProximityFactor(ruins, locInHyper);
		return f;
	}


}
