package wayfarer.procgen.clusters;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.apache.log4j.Logger;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Picks the cluster centers. Each cluster gets a random direction from the core, at least MIN_ANGLE_SEPARATION away
 * from the others, and a distance between the core and the sector edge in that direction. The sector is wide and
 * short, so there's less room straight above and below the core: directions within VERTICAL_AVOID of straight up or
 * down are never picked. Rules that can't be met are relaxed step by step, so placement never fails.
 */
public class ClusterPlacement {

    public static final float LY = 2000f;

    public static final float EDGE_MARGIN = 12f * LY;
    public static final float MIN_CORE_DIST = 22f * LY;
    public static final float MIN_ABYSS_DIST = 20f * LY;
    public static final float MIN_CLUSTER_DIST = 30f * LY;
    public static final float MIN_SYSTEM_DIST = 10f * LY;
    /** Rough radius of a 4-6 system cluster, used for the system and abyss checks. */
    public static final float CLUSTER_RADIUS = 4f * LY;

    /** Minimum angle between two clusters' directions from the core, in degrees. */
    public static final float MIN_ANGLE_SEPARATION = 70f;
    /** Minimum angle between a cluster's direction and straight up or down, in degrees. */
    public static final float VERTICAL_AVOID = 25f;
    /** Distance from the core as a fraction of the way to the sector edge (minus the margin) in that direction. */
    public static final float MIN_EDGE_FRACTION = 0.65f;
    public static final float MAX_EDGE_FRACTION = 0.95f;

    public static final int SAMPLES_PER_ROUND = 200;
    public static final int RELAX_ROUNDS = 5;
    public static final float RELAX_FACTOR = 0.9f;

    /** Vanilla's SectorGen and Nexerelin's Corvus mode put the core label here. */
    public static final String CORE_LABEL_ID = "core_label_id";
    /** Nexerelin's random sector center, used when there is no core label. */
    public static final Vector2f FALLBACK_CORE_CENTER = new Vector2f(-4000f, -6000f);
    /** Offset of the Orion-Perseus Abyss label from the bottom left corner, as in WayfarerSectorProcgen.relocateAbyssLabel. */
    public static final float ABYSS_OFFSET_X = 17000f;
    public static final float ABYSS_OFFSET_Y = 5000f;

    private static final Logger log = Global.getLogger(ClusterPlacement.class);

    public static class Placement {
        /** The direction from the core, in degrees. */
        public final float angle;
        public final Vector2f location;

        public Placement(float angle, Vector2f location) {
            this.angle = angle;
            this.location = location;
        }
    }

    protected final Random random;
    protected final float w;
    protected final float h;
    protected final Vector2f coreCenter;
    protected final Vector2f abyssPoint;
    protected final List<Vector2f> existingSystems = new ArrayList<Vector2f>();
    protected final List<Placement> placed = new ArrayList<Placement>();

    public ClusterPlacement(Random random, float w, float h) {
        this.random = random;
        this.w = w;
        this.h = h;
        this.coreCenter = findCoreCenter();
        this.abyssPoint = new Vector2f(-w / 2f + ABYSS_OFFSET_X, -h / 2f + ABYSS_OFFSET_Y);
        for (StarSystemAPI system : Global.getSector().getStarSystems()) {
            existingSystems.add(new Vector2f(system.getLocation()));
        }
    }

    public List<Placement> pick(int count) {
        for (int i = 0; i < count; i++) {
            placed.add(pickOne());
        }
        return new ArrayList<Placement>(placed);
    }

    protected Placement pickOne() {
        float relax = 1f;
        Placement best = null;
        float bestViolation = Float.MAX_VALUE;

        for (int round = 0; round <= RELAX_ROUNDS; round++) {
            for (int i = 0; i < SAMPLES_PER_ROUND; i++) {
                Placement candidate = sample();
                float violation = getViolation(candidate, relax);
                if (violation <= 0f) {
                    if (round > 0) {
                        log.info("Wayfarer: placed a cluster after relaxing its distance rules to "
                                + String.format("%.0f%%", relax * 100f));
                    }
                    return candidate;
                }
                if (violation < bestViolation) {
                    bestViolation = violation;
                    best = candidate;
                }
            }
            relax *= RELAX_FACTOR;
        }

        log.warn("Wayfarer: no valid spot for a cluster, using the closest candidate (violation "
                + String.format("%.0f", bestViolation) + ")");
        return best;
    }

    protected Placement sample() {
        float angle = randomAllowedAngle();
        Vector2f dir = Misc.getUnitVectorAtDegreeAngle(angle);
        float maxDist = getDistanceToEdge(dir);
        float fraction = MIN_EDGE_FRACTION + random.nextFloat() * (MAX_EDGE_FRACTION - MIN_EDGE_FRACTION);
        Vector2f location = new Vector2f(coreCenter.x + dir.x * maxDist * fraction, coreCenter.y + dir.y * maxDist * fraction);
        return new Placement(angle, location);
    }

    /** A uniformly random angle outside the VERTICAL_AVOID bands around straight up (90) and down (270). */
    protected float randomAllowedAngle() {
        float half = 90f - VERTICAL_AVOID;
        float u = random.nextFloat() * 4f * half;
        if (u < 2f * half) return u - half;
        return 180f - half + (u - 2f * half);
    }

    protected static float angleBetween(float a, float b) {
        float diff = Math.abs(((a - b) % 360f + 360f) % 360f);
        return Math.min(diff, 360f - diff);
    }

    /** Distance from the core center along dir to the sector edge, minus the edge margin. */
    protected float getDistanceToEdge(Vector2f dir) {
        float maxX = w / 2f - EDGE_MARGIN;
        float maxY = h / 2f - EDGE_MARGIN;
        float tx = dir.x > 0 ? (maxX - coreCenter.x) / dir.x : dir.x < 0 ? (-maxX - coreCenter.x) / dir.x : Float.MAX_VALUE;
        float ty = dir.y > 0 ? (maxY - coreCenter.y) / dir.y : dir.y < 0 ? (-maxY - coreCenter.y) / dir.y : Float.MAX_VALUE;
        return Math.max(0f, Math.min(tx, ty));
    }

    /** Summed shortfall over all rules (units, angles count one light-year per degree). 0 means every rule passes. */
    protected float getViolation(Placement candidate, float relax) {
        Vector2f p = candidate.location;
        float violation = 0f;

        violation += shortfall(Misc.getDistance(p, coreCenter), MIN_CORE_DIST * relax);
        violation += shortfall(Misc.getDistance(p, abyssPoint), MIN_ABYSS_DIST * relax);

        for (Placement other : placed) {
            violation += shortfall(Misc.getDistance(p, other.location), MIN_CLUSTER_DIST * relax);
            violation += shortfall(angleBetween(candidate.angle, other.angle), MIN_ANGLE_SEPARATION * relax) * LY;
        }
        for (Vector2f system : existingSystems) {
            violation += shortfall(Misc.getDistance(p, system), (MIN_SYSTEM_DIST + CLUSTER_RADIUS) * relax);
        }

        // The abyss isn't round, so also check a ring around the center.
        for (int i = 0; i < 8; i++) {
            Vector2f dir = Misc.getUnitVectorAtDegreeAngle(i * 45f);
            Vector2f point = new Vector2f(p.x + dir.x * CLUSTER_RADIUS, p.y + dir.y * CLUSTER_RADIUS);
            if (Misc.getAbyssalDepth(point) > 0f) violation += CLUSTER_RADIUS;
        }

        return violation;
    }

    protected static float shortfall(float distance, float min) {
        return Math.max(0f, min - distance);
    }

    protected static Vector2f findCoreCenter() {
        SectorEntityToken label = Global.getSector().getHyperspace().getEntityById(CORE_LABEL_ID);
        if (label != null) return new Vector2f(label.getLocation());
        return new Vector2f(FALLBACK_CORE_CENTER);
    }
}
