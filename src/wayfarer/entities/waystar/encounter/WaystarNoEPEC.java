package wayfarer.entities.waystar.encounter;

import com.fs.starfarer.api.impl.campaign.enc.EncounterManager;
import com.fs.starfarer.api.impl.campaign.enc.EncounterPoint;

/** Copy of vanilla's SlipstreamNoEPEC (0.98.5a-RC9), changes are marked with "Wayfarer:". */
public class WaystarNoEPEC extends WaystarBaseEPEncounterCreator {
	public float getFrequencyForPoint(EncounterManager manager, EncounterPoint point) {
		// Wayfarer: waystar points (vanilla: slipstream points)
		if (!WaystarEncounters.EP_TYPE.equals(point.type)) return 0f;
		return 10f;
	}
}
