package wayfarer.entities.waystar;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CustomCampaignEntityAPI;
import com.fs.starfarer.api.campaign.listeners.SlipstreamBlockerUpdater;
import com.fs.starfarer.api.combat.CollisionGridAPI;
import com.fs.starfarer.api.impl.campaign.velfield.SlipstreamManager;
import com.fs.starfarer.api.impl.campaign.velfield.SlipstreamManager.CustomStreamBlocker;

/** Cuts new slipstreams around waystars, the way vanilla cuts them around jump points, so none run through one. */
public class WaystarSlipstreamBlocker implements SlipstreamBlockerUpdater {

    /** Registered once per save, before the new game's time pass, which already forms streams. */
    public static void register() {
        if (Global.getSector().getListenerManager().hasListenerOfClass(WaystarSlipstreamBlocker.class)) return;
        Global.getSector().getListenerManager().addListener(new WaystarSlipstreamBlocker());
    }

    @Override
    public void updateSlipstreamBlockers(CollisionGridAPI grid, SlipstreamManager manager) {
        for (CustomCampaignEntityAPI entity : Global.getSector().getHyperspace().getCustomEntities()) {
            if (!WaystarTerrainPlugin.isWaystar(entity)) continue;
            // Up to the edge of the distortion, a bit past the corona.
            float radius = entity.getRadius() * WaystarEntityPlugin.DISTORTION_RADIUS_MULT;
            grid.addObject(new CustomStreamBlocker(entity.getLocation(), radius), entity.getLocation(), radius * 2f, radius * 2f);
        }
    }
}
