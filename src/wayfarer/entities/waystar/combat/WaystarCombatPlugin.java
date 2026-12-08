package wayfarer.entities.waystar.combat;

import java.util.List;

import com.fs.starfarer.api.GameState;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CustomCampaignEntityAPI;
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.util.Misc;

import wayfarer.entities.waystar.WaystarTerrainPlugin;

/**
 * Shows the closest waystar in the background of battles fought near one, and of simulations started there. Added by
 * {@link wayfarer.combat.WayfarerCombatPlugin} at the start of every battle.
 */
public class WaystarCombatPlugin extends BaseEveryFrameCombatPlugin {

    /** How far from its center a waystar shows up in battles, as a multiple of its radius. */
    private static final float RANGE_MULT = 10f;

    private boolean checked;

    @Override
    public void advance(float amount, List<InputEventAPI> events) {
        if (checked) return;
        checked = true;

        CombatEngineAPI engine = Global.getCombatEngine();
        if (Global.getCurrentState() != GameState.COMBAT) return;
        if (!engine.isInCampaign() && !engine.isInCampaignSim()) return;
        CampaignFleetAPI fleet = Global.getSector().getPlayerFleet();
        if (fleet == null) return;

        CustomCampaignEntityAPI closest = null;
        float closestLevel = 1f;
        for (CustomCampaignEntityAPI entity : fleet.getContainingLocation().getCustomEntities()) {
            if (!WaystarTerrainPlugin.isWaystar(entity)) continue;
            float level = Misc.getDistance(fleet.getLocation(), entity.getLocation()) / (entity.getRadius() * RANGE_MULT);
            if (level < closestLevel) {
                closest = entity;
                closestLevel = level;
            }
        }
        if (closest == null) return;

        float angle = Misc.getAngleInDegrees(fleet.getLocation(), closest.getLocation());
        engine.addLayeredRenderingPlugin(new WaystarCombatRenderer(closest.getRadius(), angle, closestLevel));
    }
}
