package wayfarer.navigation;

import java.util.List;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignClockAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.ai.ModularFleetAIAPI;
import com.fs.starfarer.api.campaign.ai.TacticalModulePlugin;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.util.Misc;

import wayfarer.entities.waystar.WaystarTerrainPlugin;
import wayfarer.terrain.WayfarerHyperspaceTerrainPlugin;

/**
 * Hyperspace travel of one NPC fleet: follows a route that avoids clouds, and swings by waystars near it. Only steps in
 * while the fleet is just travelling; chasing, searching, fleeing and everything outside hyperspace stay vanilla.
 *
 * Kept per navigation module through PatchLib, so nothing of it is saved.
 */
public class FleetNavigation {

    /** Memory flag that keeps a fleet on vanilla movement. */
    public static final String DISABLE_KEY = "$wayfarer_vanillaHyperspaceNav";
    /** Set by vanilla's tactical module while the fleet runs from something. */
    public static final String FLEEING_FROM_KEY = "$ai_fleeingFrom";

    /** Within this distance of the destination vanilla takes over, so it is reached exactly. */
    public static final float FINAL_APPROACH = 3000f;
    public static final float REPLAN_DESTINATION_MOVED = 1000f;
    public static final float REPLAN_OFF_ROUTE = 1500f;
    public static final float REPLAN_DAYS = 3f;
    public static final float SLIPSTREAM_CHECK_DAYS = 0.25f;
    public static final float WAYSTAR_CHECK_DAYS = 0.5f;
    public static final float WAYSTAR_COOLDOWN_DAYS = 30f;

    private final Vector2f steeringPoint = new Vector2f();

    private WayfarerHyperspaceTerrainPlugin hyperspace;
    /** Another mod can replace the hyperspace terrain plugin, then the lookup isn't repeated every frame. */
    private boolean hyperspaceLookedUp;
    private WaystarTerrainPlugin waystars;

    private FleetRoute route;
    private boolean planned;
    private final Vector2f plannedDestination = new Vector2f();
    private long plannedAt;

    private boolean inSlipstream;
    private long slipstreamCheckedAt;

    private WaystarPass pass;
    private long waystarCheckedAt;
    private SectorEntityToken lastWaystar;
    private long lastWaystarAt;

    /** The point the fleet should steer towards instead of the destination, or null to leave it to vanilla. */
    public Vector2f getSteeringPoint(CampaignFleetAPI fleet, Vector2f destination) {
        if (!isJustTravelling(fleet)) {
            reset();
            return null;
        }
        if (!hyperspaceLookedUp) {
            hyperspace = WayfarerHyperspaceTerrainPlugin.get();
            hyperspaceLookedUp = true;
        }
        HyperspaceNavGrid grid = hyperspace != null ? hyperspace.getNavGrid() : null;
        if (grid == null) return null;
        if (Misc.getDistance(fleet.getLocation(), destination) < FINAL_APPROACH) {
            endPass();
            return null;
        }

        CampaignClockAPI clock = Global.getSector().getClock();
        if (clock.getElapsedDaysSince(slipstreamCheckedAt) >= SLIPSTREAM_CHECK_DAYS) {
            slipstreamCheckedAt = clock.getTimestamp();
            inSlipstream = Misc.isInsideSlipstream(fleet);
        }
        if (inSlipstream) {
            endPass();
            return null;
        }

        if (followPass(fleet, destination, clock)) return steeringPoint;
        return followRoute(fleet, destination, grid, clock);
    }

    private boolean isJustTravelling(CampaignFleetAPI fleet) {
        if (fleet.isPlayerFleet() || !fleet.isInHyperspace() || fleet.isInHyperspaceTransition()) return false;
        if (!(fleet.getAI() instanceof ModularFleetAIAPI ai)) return false;
        TacticalModulePlugin tactical = ai.getTacticalModule();
        if (tactical.getTarget() != null || tactical.isFleeing() || tactical.isMaintainingContact()) return false;
        MemoryAPI memory = fleet.getMemoryWithoutUpdate();
        return !memory.contains(FLEEING_FROM_KEY) && !memory.getBoolean(DISABLE_KEY);
    }

    private boolean followPass(CampaignFleetAPI fleet, Vector2f destination, CampaignClockAPI clock) {
        if (pass == null) {
            if (clock.getElapsedDaysSince(waystarCheckedAt) < WAYSTAR_CHECK_DAYS) return false;
            waystarCheckedAt = clock.getTimestamp();
            if (waystars == null) waystars = WaystarTerrainPlugin.get(fleet.getContainingLocation());
            if (waystars == null) return false;
            SectorEntityToken onCooldown = clock.getElapsedDaysSince(lastWaystarAt) < WAYSTAR_COOLDOWN_DAYS ? lastWaystar : null;
            // While following a route, steeringPoint still holds last frame's point on it.
            Vector2f heading = route != null ? steeringPoint : destination;
            pass = WaystarPass.tryStart(fleet, destination, heading, waystars, onCooldown);
            if (pass == null) return false;
        }
        if (pass.advance(fleet, destination, steeringPoint)) return true;
        endPass();
        return false;
    }

    private void endPass() {
        if (pass == null) return;
        lastWaystar = pass.getWaystar();
        lastWaystarAt = Global.getSector().getClock().getTimestamp();
        pass = null;
        planned = false;
    }

    private Vector2f followRoute(CampaignFleetAPI fleet, Vector2f destination, HyperspaceNavGrid grid, CampaignClockAPI clock) {
        boolean destinationMoved = !planned || Misc.getDistance(plannedDestination, destination) > REPLAN_DESTINATION_MOVED;
        float offRoute = route != null ? route.getSteeringPoint(fleet.getLocation(), steeringPoint) : 0f;
        boolean stale = destinationMoved || offRoute > REPLAN_OFF_ROUTE || clock.getElapsedDaysSince(plannedAt) > REPLAN_DAYS;

        if (stale && grid.tryUsePlan()) {
            planned = true;
            plannedDestination.set(destination);
            plannedAt = clock.getTimestamp();
            List<Vector2f> waypoints = grid.findRoute(fleet.getLocation(), destination);
            route = waypoints != null ? new FleetRoute(grid, waypoints, getSeed(fleet)) : null;
            if (route == null) return null;
            route.getSteeringPoint(fleet.getLocation(), steeringPoint);
        } else if (destinationMoved) {
            // Out of searches this frame, and the old route leads somewhere else.
            return null;
        }
        return route != null ? steeringPoint : null;
    }

    private void reset() {
        endPass();
        route = null;
        planned = false;
    }

    public static long getSeed(CampaignFleetAPI fleet) {
        return fleet.getId().hashCode();
    }
}
