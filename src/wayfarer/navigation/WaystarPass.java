package wayfarer.navigation;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.SectorEntityToken.VisibilityLevel;
import com.fs.starfarer.api.util.Misc;

import wayfarer.entities.waystar.WaystarTerrainPlugin;

/**
 * A travelling fleet swinging by a waystar near its route to pick up some of its coating: it moves slowly (like holding
 * S or going dark) near the corona, follows the outer corona around the waystar and leaves once its destination is clear
 * of the waystar, without stopping. Called off
 * as soon as a hostile fleet it can see is at the waystar.
 */
public class WaystarPass {

    /** Only for fleets with less than this share of the maximum coating. */
    public static final float MAX_CHARGE_SHARE = 0.5f;
    /** How far ahead along the fleet's heading a waystar may be. */
    public static final float TRIGGER_RANGE = 3500f;
    /** How far to the side of the fleet's heading a waystar may be. */
    public static final float MAX_SIDEWAYS = 2500f;
    /** The fleet circles at this share of the corona radius. */
    public static final float RING_SHARE = 0.6f;
    /** The arc is left once the straight line to the destination stays this far out, as a share of the ring. */
    public static final float CLEAR_SHARE = 0.9f;
    /** How far ahead on the ring the fleet steers, in degrees. */
    public static final float RING_LEAD = 30f;
    public static final float APPROACH_LEAD = 10f;
    /** The fleet moves slowly from this far outside the corona on. */
    public static final float SLOW_MARGIN = 500f;
    /** Hostiles this far beyond the corona count as being at the waystar. */
    public static final float HOSTILE_RANGE = 1500f;
    public static final float HOSTILE_CHECK_DAYS = 0.25f;
    public static final float MAX_ARC = 200f;
    public static final float MAX_DAYS = 5f;
    /**
     * The steering point is pushed at least this far out along its direction: vanilla's navigation treats a close point as
     * nearly reached and brakes for it.
     */
    public static final float MIN_STEER_DISTANCE = 1000f;

    private final SectorEntityToken waystar;
    /** 1 to pass counter-clockwise around the waystar, -1 clockwise. */
    private final int direction;
    private final long startedAt;
    private long hostileCheckedAt;
    private boolean onRing;
    /** Stays on once the fleet started moving slowly: vanilla stops a fleet for a moment every time it stops going slow. */
    private boolean slow;
    private float lastAngle;
    private float arc;

    private WaystarPass(SectorEntityToken waystar, int direction) {
        this.waystar = waystar;
        this.direction = direction;
        startedAt = Global.getSector().getClock().getTimestamp();
        hostileCheckedAt = startedAt;
    }

    public SectorEntityToken getWaystar() {
        return waystar;
    }

    /**
     * A pass by the waystar ahead of the fleet, or null if none is worth it.
     *
     * @param heading the point the fleet is heading for right now, on its route or its destination.
     */
    public static WaystarPass tryStart(CampaignFleetAPI fleet, Vector2f destination, Vector2f heading,
                                       WaystarTerrainPlugin terrain, SectorEntityToken onCooldown) {
        if (WaystarTerrainPlugin.getEfficiency(fleet) >= WaystarTerrainPlugin.getMaxEfficiency() * MAX_CHARGE_SHARE) return null;

        Vector2f location = fleet.getLocation();
        float toDestination = Misc.getDistance(location, destination);
        float toHeading = Misc.getDistance(location, heading);
        if (toDestination <= 0f || toHeading <= 0f) return null;
        float headingX = (heading.x - location.x) / toHeading;
        float headingY = (heading.y - location.y) / toHeading;

        SectorEntityToken best = null;
        float bestAhead = Float.MAX_VALUE;
        float bestSideways = 0f;
        for (SectorEntityToken waystar : terrain.getWaystars()) {
            if (waystar == onCooldown) continue;
            float corona = WaystarTerrainPlugin.getCoronaRadius(waystar);
            // Fleets headed for the waystar itself, like the ones camping it.
            if (Misc.getDistance(destination, waystar.getLocation()) < corona * 2f) continue;

            float x = waystar.getLocation().x - location.x;
            float y = waystar.getLocation().y - location.y;
            float ahead = x * headingX + y * headingY;
            float sideways = headingX * y - headingY * x;
            if (ahead <= 0f || ahead > TRIGGER_RANGE || ahead > toDestination - corona) continue;
            if (Math.abs(sideways) > MAX_SIDEWAYS) continue;
            if (ahead < bestAhead) {
                best = waystar;
                bestAhead = ahead;
                bestSideways = sideways;
            }
        }
        if (best == null || isHostileAt(fleet, best)) return null;
        return new WaystarPass(best, bestSideways >= 0f ? 1 : -1);
    }

    /**
     * Writes the steering point into result and makes the fleet move slowly near the corona.
     *
     * @return false once the pass is over.
     */
    public boolean advance(CampaignFleetAPI fleet, Vector2f destination, Vector2f result) {
        if (!waystar.isAlive() || waystar.getContainingLocation() != fleet.getContainingLocation()) return false;
        float elapsed = Global.getSector().getClock().getElapsedDaysSince(startedAt);
        if (elapsed > MAX_DAYS) return false;
        if (Global.getSector().getClock().getElapsedDaysSince(hostileCheckedAt) >= HOSTILE_CHECK_DAYS) {
            hostileCheckedAt = Global.getSector().getClock().getTimestamp();
            if (isHostileAt(fleet, waystar)) return false;
        }

        Vector2f center = waystar.getLocation();
        float corona = WaystarTerrainPlugin.getCoronaRadius(waystar);
        float ring = corona * RING_SHARE;
        float distance = Misc.getDistance(fleet.getLocation(), center);
        float angle = Misc.getAngleInDegrees(center, fleet.getLocation());

        if (!onRing && distance < ring * 1.05f) {
            onRing = true;
            lastAngle = angle;
        }
        if (onRing) {
            arc += Math.abs(Misc.getAngleDiff(lastAngle, angle));
            lastAngle = angle;
            if (arc > MAX_ARC || isLineClear(fleet.getLocation(), destination, center, ring * CLEAR_SHARE)) return false;
            setOnRing(result, center, ring, angle + direction * RING_LEAD);
        } else {
            float tangent = (float) Math.toDegrees(Math.acos(Math.min(1f, ring / distance)));
            setOnRing(result, center, ring, angle + direction * (tangent + APPROACH_LEAD));
        }
        keepAway(fleet.getLocation(), result, MIN_STEER_DISTANCE);

        // As vanilla's tactical module does for storms.
        if (distance < corona + fleet.getRadius() + SLOW_MARGIN) slow = true;
        if (slow) fleet.goSlowOneFrame(false);
        return true;
    }

    private static void keepAway(Vector2f from, Vector2f point, float minDistance) {
        float distance = Misc.getDistance(from, point);
        if (distance >= minDistance || distance <= 0f) return;
        float scale = minDistance / distance;
        point.set(from.x + (point.x - from.x) * scale, from.y + (point.y - from.y) * scale);
    }

    private static void setOnRing(Vector2f result, Vector2f center, float ring, float angle) {
        Vector2f direction = Misc.getUnitVectorAtDegreeAngle(angle);
        result.set(center.x + direction.x * ring, center.y + direction.y * ring);
    }

    private static boolean isLineClear(Vector2f from, Vector2f to, Vector2f center, float radius) {
        float t = FleetRoute.project(center, from, to);
        float x = from.x + (to.x - from.x) * t - center.x;
        float y = from.y + (to.y - from.y) * t - center.y;
        return x * x + y * y > radius * radius;
    }

    private static boolean isHostileAt(CampaignFleetAPI fleet, SectorEntityToken waystar) {
        float range = WaystarTerrainPlugin.getCoronaRadius(waystar) + HOSTILE_RANGE;
        for (CampaignFleetAPI other : fleet.getContainingLocation().getFleets()) {
            if (other == fleet) continue;
            if (Misc.getDistanceSq(other.getLocation(), waystar.getLocation()) > range * range) continue;
            if (!other.isHostileTo(fleet)) continue;
            if (other.getVisibilityLevelTo(fleet) == VisibilityLevel.NONE) continue;
            return true;
        }
        return false;
    }
}
