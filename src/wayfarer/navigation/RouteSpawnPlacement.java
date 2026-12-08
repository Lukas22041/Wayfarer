package wayfarer.navigation;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.JumpPointAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.impl.campaign.fleets.RouteLocationCalculator;
import com.fs.starfarer.api.util.Misc;

import wayfarer.terrain.WayfarerHyperspaceTerrainPlugin;

/**
 * Fleets spawned from abstract routes are put on the straight line between the two ends of their hyperspace leg. This
 * moves them to the same share of the way along the route the leg would actually take, so they don't appear in the
 * middle of clouds they would have avoided.
 */
public final class RouteSpawnPlacement {

    /** Share of vanilla's random scatter around the line that is kept around the route. */
    public static final float SCATTER_KEPT = 0.3f;

    private RouteSpawnPlacement() {
    }

    /** Called after vanilla's RouteLocationCalculator.setLocation(fleet, progress, from, to) placed the fleet. */
    public static void place(CampaignFleetAPI fleet, SectorEntityToken from, SectorEntityToken to) {
        if (fleet.isPlayerFleet()) return;
        LocationAPI location = fleet.getContainingLocation();
        if (location == null || !location.isHyperspace()) return;
        Vector2f[] leg = getHyperspaceLeg(fleet.getFaction(), from, to);
        if (leg == null) return;

        WayfarerHyperspaceTerrainPlugin hyperspace = WayfarerHyperspaceTerrainPlugin.get();
        HyperspaceNavGrid grid = hyperspace != null ? hyperspace.getNavGrid() : null;
        if (grid == null) return;
        FleetRoute route = grid.getLegRoute(leg[0], leg[1]);
        if (route == null) return;

        float progress = FleetRoute.project(fleet.getLocation(), leg[0], leg[1]);
        Vector2f onLine = Misc.interpolateVector(leg[0], leg[1], progress);
        Vector2f scatter = Vector2f.sub(fleet.getLocation(), onLine, new Vector2f());
        scatter.scale(SCATTER_KEPT);

        Vector2f point = route.getPointAt(progress);
        fleet.setLocation(point.x + scatter.x, point.y + scatter.y);
    }

    /**
     * The hyperspace part of vanilla's straight line, picked the same way RouteLocationCalculator.setLocation does
     * (0.98.5a-RC9). Null when that branch doesn't put the fleet on a line through hyperspace.
     */
    private static Vector2f[] getHyperspaceLeg(FactionAPI faction, SectorEntityToken from, SectorEntityToken to) {
        if (to == null) to = from;
        if (from == null) from = to;
        if (from == null || from == to) return null;

        if (from.isInHyperspace() && to.isInHyperspace()) {
            return new Vector2f[] {from.getLocation(), to.getLocation()};
        }
        if (from.getContainingLocation() == to.getContainingLocation()) return null;

        if (from.isInHyperspace() != to.isInHyperspace()) {
            SectorEntityToken inSystem = from.isInHyperspace() ? to : from;
            SectorEntityToken inHyper = from.isInHyperspace() ? from : to;
            JumpPointAPI jumpPoint = RouteLocationCalculator.findJumpPointToUse(faction, inSystem);
            if (jumpPoint == null) return null;
            return new Vector2f[] {Misc.getSystemJumpPointHyperExitLocation(jumpPoint), inHyper.getLocation()};
        }

        JumpPointAPI first = RouteLocationCalculator.findJumpPointToUse(faction, from);
        JumpPointAPI second = RouteLocationCalculator.findJumpPointToUse(faction, to);
        if (first == null || second == null) return null;
        return new Vector2f[] {Misc.getSystemJumpPointHyperExitLocation(first), Misc.getSystemJumpPointHyperExitLocation(second)};
    }
}
