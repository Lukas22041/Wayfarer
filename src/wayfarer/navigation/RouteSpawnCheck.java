package wayfarer.navigation;

import java.util.Map;
import java.util.WeakHashMap;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.RouteData;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.RouteSegment;
import com.fs.starfarer.api.util.Misc;

import wayfarer.terrain.WayfarerHyperspaceTerrainPlugin;

/**
 * The route manager spawns a route's fleet once the fleet's position on vanilla's straight line comes within range of
 * the player. Since {@link RouteSpawnPlacement} then moves the fleet onto the route, the range check uses the position on
 * the same shared route instead, for every route. Kept per route manager through PatchLib, so nothing of it is saved.
 */
public class RouteSpawnCheck {

    /** New legs worked out per frame, the rest count as out of range until their turn. */
    public static final int LEGS_PER_FRAME = 10;

    /** Never in spawn range, for routes whose leg isn't worked out yet. */
    private static final Vector2f FAR_AWAY = new Vector2f(1e9f, 1e9f);

    private static class Leg {
        Vector2f start;
        Vector2f end;
        FleetRoute route;
    }

    private static final Leg STRAIGHT = new Leg();

    private final Map<RouteSegment, Leg> legs = new WeakHashMap<RouteSegment, Leg>();
    private WayfarerHyperspaceTerrainPlugin hyperspace;
    private boolean hyperspaceLookedUp;
    private long frame;
    private int legsLeft;

    /** Where the route manager should think the route's fleet is, given vanilla's interpolated position. */
    public Vector2f getLocation(RouteData data, Vector2f vanilla) {
        RouteSegment segment = data.getCurrent();
        if (segment == null || vanilla == null) return vanilla;

        Leg leg = legs.get(segment);
        if (leg == null) {
            Vector2f[] ends = getTransitLine(segment);
            if (ends == null) {
                leg = STRAIGHT;
            } else {
                HyperspaceNavGrid grid = getGrid();
                if (grid == null) return vanilla;
                if (!grid.isLegRouteKnown(ends[0], ends[1]) && !tryUseLeg()) return FAR_AWAY;
                leg = new Leg();
                leg.start = ends[0];
                leg.end = ends[1];
                leg.route = grid.getLegRoute(ends[0], ends[1]);
            }
            legs.put(segment, leg);
        }
        if (leg.route == null) return vanilla;
        return leg.route.getPointAt(FleetRoute.project(vanilla, leg.start, leg.end));
    }

    private HyperspaceNavGrid getGrid() {
        if (!hyperspaceLookedUp) {
            hyperspace = WayfarerHyperspaceTerrainPlugin.get();
            hyperspaceLookedUp = true;
        }
        return hyperspace != null ? hyperspace.getNavGrid() : null;
    }

    private boolean tryUseLeg() {
        // The route manager is a script, it doesn't run while the game is paused, so the clock moves every frame.
        long now = Global.getSector().getClock().getTimestamp();
        if (now != frame) {
            frame = now;
            legsLeft = LEGS_PER_FRAME;
        }
        if (legsLeft <= 0) return false;
        legsLeft--;
        return true;
    }

    /**
     * The line vanilla moves an abstract route along (RouteData.getInterpolatedHyperLocation), and places its fleets on
     * while in hyperspace transit (RouteFleetAssignmentAI and its copies in other mods): from one end's hyperspace
     * location to the other's. That covers segments between two locations and between two points in hyperspace. Null
     * for segments without a second end or within one star system.
     */
    public static Vector2f[] getTransitLine(RouteSegment segment) {
        if (segment.from == null || segment.to == null) return null;
        LocationAPI from = segment.from.getContainingLocation();
        LocationAPI to = segment.to.getContainingLocation();
        if (from == null || to == null || (from == to && !from.isHyperspace())) return null;
        Vector2f start = segment.from.getLocationInHyperspace();
        Vector2f end = segment.to.getLocationInHyperspace();
        if (start == null || end == null || Misc.getDistanceSq(start, end) < 1f) return null;
        return new Vector2f[] {new Vector2f(start), new Vector2f(end)};
    }
}
