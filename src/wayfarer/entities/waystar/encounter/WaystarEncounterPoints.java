package wayfarer.entities.waystar.encounter;

import java.util.ArrayList;
import java.util.List;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CustomCampaignEntityAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.impl.campaign.enc.EncounterPoint;
import com.fs.starfarer.api.impl.campaign.enc.EncounterPointProvider;
import com.fs.starfarer.api.util.Misc;

import wayfarer.entities.waystar.WaystarTerrainPlugin;

/**
 * One encounter point per waystar, at its center, with the waystar as the point's custom object. Offered under the
 * same conditions as vanilla's slipstream points in EncounterManager.generateEncounterPoints: within 10000 units of
 * the player fleet and less than 90 degrees off its heading.
 */
public class WaystarEncounterPoints implements EncounterPointProvider {

    @Override
    public List<EncounterPoint> generateEncounterPoints(LocationAPI where) {
        if (!where.isHyperspace()) return null;

        List<EncounterPoint> result = new ArrayList<>();
        CampaignFleetAPI pf = Global.getSector().getPlayerFleet();
        float velAngle = Misc.getAngleInDegrees(pf.getVelocity());
        if (pf.getVelocity().length() < 10f) {
            velAngle = pf.getFacing();
        }
        for (CustomCampaignEntityAPI entity : where.getCustomEntities()) {
            if (!WaystarTerrainPlugin.isWaystar(entity)) continue;

            Vector2f p = entity.getLocation();
            if (Misc.getDistance(pf.getLocation(), p) > 10000f) continue;
            float diff = Misc.getAngleDiff(velAngle, Misc.getAngleInDegrees(pf.getLocation(), p));
            if (diff >= 90f) continue;

            EncounterPoint ep = new EncounterPoint("wayfarer_waystar_" + entity.getId(), where, new Vector2f(p), WaystarEncounters.EP_TYPE);
            ep.custom = entity;
            result.add(ep);
        }
        return result;
    }
}
