package wayfarer.navigation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.util.Misc;

/** A fleet's own copy of a route: shifted sideways by a per-fleet offset and rounded off, then followed. */
public class FleetRoute {

    /** Largest sideways shift of a waypoint. */
    public static final float MAX_OFFSET = 400f;
    /** How much of the previous waypoint's shift carries over, so the shift drifts instead of jumping. */
    public static final float OFFSET_CARRY = 0.8f;
    public static final int SMOOTHING_PASSES = 2;
    /** The fleet steers towards the point this far ahead along the route. */
    public static final float LOOKAHEAD = 2000f;

    private final List<Vector2f> points;
    /** Length of the route up to each point. */
    private final float[] lengthTo;
    private int segment;

    public FleetRoute(HyperspaceNavGrid grid, List<Vector2f> waypoints, long seed) {
        points = smooth(offset(grid, waypoints, seed));
        lengthTo = new float[points.size()];
        for (int i = 1; i < points.size(); i++) lengthTo[i] = lengthTo[i - 1] + Misc.getDistance(points.get(i - 1), points.get(i));
    }

    /** Sideways shift of each inner waypoint, smaller where the full shift would lead into clouds. */
    private static List<Vector2f> offset(HyperspaceNavGrid grid, List<Vector2f> waypoints, long seed) {
        Random random = new Random(seed);
        List<Vector2f> result = new ArrayList<Vector2f>(waypoints.size());
        result.add(waypoints.get(0));
        float shift = random.nextFloat() * 2f - 1f;
        for (int i = 1; i < waypoints.size() - 1; i++) {
            Vector2f before = waypoints.get(i - 1);
            Vector2f point = waypoints.get(i);
            Vector2f after = waypoints.get(i + 1);
            shift = OFFSET_CARRY * shift + (1f - OFFSET_CARRY) * (random.nextFloat() * 2f - 1f);

            Vector2f side = new Vector2f(before.y - after.y, after.x - before.x);
            if (side.lengthSquared() > 0f) side.normalise();
            side.scale(shift * MAX_OFFSET);
            Vector2f moved = Vector2f.add(point, side, new Vector2f());
            if (grid.getCostAt(moved) > grid.getCostAt(point) + 0.05f) {
                side.scale(0.3f);
                Vector2f.add(point, side, moved);
            }
            result.add(moved);
        }
        result.add(waypoints.get(waypoints.size() - 1));
        return result;
    }

    /** Chaikin corner cutting, keeping both ends. */
    private static List<Vector2f> smooth(List<Vector2f> points) {
        for (int pass = 0; pass < SMOOTHING_PASSES; pass++) {
            List<Vector2f> result = new ArrayList<Vector2f>(points.size() * 2);
            result.add(points.get(0));
            for (int i = 0; i < points.size() - 1; i++) {
                Vector2f a = points.get(i);
                Vector2f b = points.get(i + 1);
                result.add(new Vector2f(a.x * 0.75f + b.x * 0.25f, a.y * 0.75f + b.y * 0.25f));
                result.add(new Vector2f(a.x * 0.25f + b.x * 0.75f, a.y * 0.25f + b.y * 0.75f));
            }
            result.add(points.get(points.size() - 1));
            points = result;
        }
        return points;
    }

    public List<Vector2f> getPoints() {
        return points;
    }

    public Vector2f getEnd() {
        return points.get(points.size() - 1);
    }

    /**
     * Moves the fleet's progress to the closest of the next few segments and writes the steering point into result.
     *
     * @return the fleet's distance from the route.
     */
    public float getSteeringPoint(Vector2f location, Vector2f result) {
        int bestSegment = segment;
        float bestT = 0f;
        float bestDistanceSq = Float.MAX_VALUE;
        int maxSegment = Math.min(points.size() - 2, segment + 8);
        for (int i = segment; i <= maxSegment; i++) {
            Vector2f a = points.get(i);
            Vector2f b = points.get(i + 1);
            float t = project(location, a, b);
            float x = a.x + (b.x - a.x) * t - location.x;
            float y = a.y + (b.y - a.y) * t - location.y;
            float distanceSq = x * x + y * y;
            if (distanceSq < bestDistanceSq) {
                bestDistanceSq = distanceSq;
                bestSegment = i;
                bestT = t;
            }
        }
        segment = bestSegment;

        float remaining = LOOKAHEAD;
        int i = segment;
        Vector2f a = points.get(i);
        Vector2f b = points.get(i + 1);
        float x = a.x + (b.x - a.x) * bestT;
        float y = a.y + (b.y - a.y) * bestT;
        while (true) {
            float left = Misc.getDistance(x, y, b.x, b.y);
            if (left >= remaining) {
                float f = left > 0f ? remaining / left : 0f;
                result.set(x + (b.x - x) * f, y + (b.y - y) * f);
                break;
            }
            remaining -= left;
            i++;
            if (i >= points.size() - 1) {
                result.set(b);
                break;
            }
            x = b.x;
            y = b.y;
            b = points.get(i + 1);
        }
        return (float) Math.sqrt(bestDistanceSq);
    }

    /** The point the given share of the way along the route. */
    public Vector2f getPointAt(float fraction) {
        float wanted = lengthTo[lengthTo.length - 1] * Math.max(0f, Math.min(1f, fraction));
        int index = Arrays.binarySearch(lengthTo, wanted);
        if (index >= 0) return new Vector2f(points.get(index));
        int next = Math.min(-index - 1, points.size() - 1);
        Vector2f a = points.get(next - 1);
        Vector2f b = points.get(next);
        float length = lengthTo[next] - lengthTo[next - 1];
        float f = length > 0f ? (wanted - lengthTo[next - 1]) / length : 0f;
        return new Vector2f(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f);
    }

    /** Position of the point's projection on the segment, from 0 at a to 1 at b. */
    public static float project(Vector2f point, Vector2f a, Vector2f b) {
        float dx = b.x - a.x;
        float dy = b.y - a.y;
        float lengthSq = dx * dx + dy * dy;
        if (lengthSq <= 0f) return 0f;
        float t = ((point.x - a.x) * dx + (point.y - a.y) * dy) / lengthSq;
        return Math.max(0f, Math.min(1f, t));
    }
}
