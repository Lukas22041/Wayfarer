package wayfarer.procgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.procgen.Constellation;
import com.fs.starfarer.api.impl.campaign.terrain.HyperspaceTerrainPlugin;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

import wayfarer.WayfarerSettings;
import wayfarer.WayfarerUtils;
import wayfarer.entities.waystar.WaystarTerrainPlugin;
import wayfarer.procgen.clusters.ClusterGenerator;

/**
 * Places the sector's waystars on a new game, after procgen and the economy load, so they keep their distance from
 * the systems vanilla, Wayfarer and most mods have placed by then.
 *
 * Candidate spots lie on a jittered grid. Spots that break a hard rule (edge, abyss, core, constellations, systems,
 * clusters, deep fog) are dropped. The rest are weighted by how cloudy their surroundings are (a mix of fog and clear
 * space, next to a large open space rather than in or across a lane). Each pick draws a few spots by weight and keeps
 * the one furthest from the waystars already placed, so they spread evenly. A small, frayed pocket of fog is cleared
 * around each one. Placement stops at the configured count or when no spot is left.
 */
public class WaystarPlacement {

    public static final float LY = 2000f;

    public static final float GRID_STEP = 0.5f * LY;
    public static final float EDGE_MARGIN = 6f * LY;
    /** The abyssal depth has to be 0 at the spot and on a ring this far around it. */
    public static final float ABYSS_CLEARANCE = 1f * LY;
    public static final int ABYSS_RING_POINTS = 8;
    /** From every core system that isn't part of a cluster. */
    public static final float MIN_CORE_DIST = 5f * LY;
    /** Added to the distance from a constellation's center to its furthest system. */
    public static final float CONSTELLATION_MARGIN = 1f * LY;
    public static final float MIN_SYSTEM_DIST = 1f * LY;
    public static final float MIN_CLUSTER_DIST = 2f * LY;
    public static final float MIN_WAYSTAR_DIST = 3f * LY;

    /** Half the side of the square around a spot that its share of clear tiles is measured in. */
    public static final float DENSITY_RADIUS = 0.5f * LY;
    /**
     * Cloud weight by the share of clear tiles: 0 below MIN_CLEAR, rising from DEEP_WEIGHT to 1 at PEAK_LOW, 1 up to
     * PEAK_HIGH, then falling to FULLY_CLEAR_WEIGHT for fully clear space. The peak sits on the foggy side of half and
     * half, since the fog cleared around each waystar opens it up further.
     */
    public static final float MIN_CLEAR = 0.15f;
    public static final float PEAK_LOW = 0.25f;
    public static final float PEAK_HIGH = 0.5f;
    public static final float DEEP_WEIGHT = 0.4f;
    public static final float FULLY_CLEAR_WEIGHT = 0.15f;

    /**
     * Waystars look best at the fog's edge next to large open spaces, not in the narrow lanes the nebula arcs cut. The
     * share of clear tiles is measured in squares of OPEN_SPACE_RADIUS around points OPEN_SPACE_DIST away in
     * OPEN_SPACE_DIRECTIONS directions, and the clearest one sets a factor that rises from OPEN_SPACE_MIN_FACTOR at
     * OPEN_SPACE_LOW to 1 at OPEN_SPACE_HIGH. Lanes measured 0.1 to 0.5, edges of large open spaces 0.95.
     */
    public static final float OPEN_SPACE_DIST = 2f * LY;
    public static final float OPEN_SPACE_RADIUS = 1.25f * LY;
    public static final int OPEN_SPACE_DIRECTIONS = 8;
    public static final float OPEN_SPACE_LOW = 0.5f;
    public static final float OPEN_SPACE_HIGH = 0.9f;
    public static final float OPEN_SPACE_MIN_FACTOR = 0.1f;

    /**
     * Lanes and spots that block them: solid fog on two opposite sides. For every axis, the fog share (by raw empty
     * tiles, so patchy fog counts as half) is measured in squares on both sides, and the lower of the two is the
     * axis' score. The highest score over LANE_AXES axes, at a narrow and a wide scale for wider lanes, sets a factor
     * that falls from 1 at LANE_LOW to LANE_MIN_FACTOR at LANE_HIGH. Waystars in lanes measured 0.56 and up, the
     * others 0.41 and below.
     */
    public static final int LANE_AXES = 8;
    public static final float LANE_NARROW_DIST = 1.25f * LY;
    public static final float LANE_NARROW_RADIUS = 0.5f * LY;
    public static final float LANE_WIDE_DIST = 1.75f * LY;
    public static final float LANE_WIDE_RADIUS = 0.75f * LY;
    public static final float LANE_LOW = 0.4f;
    public static final float LANE_HIGH = 0.6f;
    public static final float LANE_MIN_FACTOR = 0.1f;

    /**
     * Fog cleared around each waystar: every tile within its radius plus FOG_CORE_EXTRA, then tiles up to
     * FOG_FRAYED_EXTRA further out with a chance falling from 1 to 0, so the edge frays instead of forming a circle.
     */
    public static final float FOG_CORE_EXTRA = 150f;
    public static final float FOG_FRAYED_EXTRA = 250f;

    /**
     * Each pick draws this many spots by weight and keeps the one furthest from the waystars already placed (best
     * candidate sampling), which spreads them evenly. More samples spread them more evenly but let the weights matter
     * less.
     */
    public static final int SPACING_SAMPLES = 15;

    protected static class Candidate {
        final float x;
        final float y;
        final float cloudWeight;
        float nearestWaystarDist = Float.MAX_VALUE;

        Candidate(float x, float y, float cloudWeight) {
            this.x = x;
            this.y = y;
            this.cloudWeight = cloudWeight;
        }
    }

    /** A circle no waystar may be placed in. */
    protected static class Blocker {
        final Vector2f center;
        final float radius;

        Blocker(Vector2f center, float radius) {
            this.center = center;
            this.radius = radius;
        }
    }

    protected final Random random;
    protected final LocationAPI hyperspace = Global.getSector().getHyperspace();
    protected final float w = Global.getSettings().getFloat("sectorWidth");
    protected final float h = Global.getSettings().getFloat("sectorHeight");

    protected final List<Blocker> core = new ArrayList<Blocker>();
    protected final List<Blocker> constellations = new ArrayList<Blocker>();
    protected final List<Blocker> systems = new ArrayList<Blocker>();
    protected final List<Blocker> clusters = new ArrayList<Blocker>();

    protected int[][] tiles;
    protected float tileSize;
    protected float tilesLeft;
    protected float tilesBottom;
    /** Summed-area tables: the number of clear (see isClear) or empty tiles with an index below i and below j. */
    protected int[][] clearSums;
    protected int[][] emptySums;

    public WaystarPlacement() {
        String seed = Global.getSector().getSeedString();
        random = new Random(seed != null ? seed.hashCode() : 0L);
    }

    public static void generate() {
        new WaystarPlacement().place(WayfarerSettings.waystarCount);
    }

    public void place(int count) {
        collectBlockers();
        buildTileSums();

        List<Candidate> candidates = collectCandidates();

        List<SectorEntityToken> placed = new ArrayList<SectorEntityToken>();
        while (placed.size() < count) {
            WeightedRandomPicker<Candidate> picker = new WeightedRandomPicker<Candidate>(random);
            for (Candidate c : candidates) {
                if (c.nearestWaystarDist < MIN_WAYSTAR_DIST) continue;
                picker.add(c, c.cloudWeight);
            }
            if (picker.isEmpty()) break;

            Candidate pick = null;
            for (int i = 0; i < SPACING_SAMPLES; i++) {
                Candidate sample = picker.pick();
                if (pick == null || sample.nearestWaystarDist > pick.nearestWaystarDist) pick = sample;
            }

            placed.add(WaystarTerrainPlugin.spawn(hyperspace, pick.x, pick.y, random));

            for (Candidate c : candidates) {
                float dist = Misc.getDistance(c.x, c.y, pick.x, pick.y);
                c.nearestWaystarDist = Math.min(c.nearestWaystarDist, dist);
            }
        }

        clearFog(placed);
    }

    /** After all picks, so the cleared fog doesn't change the clear shares the picks were weighted by. */
    protected void clearFog(List<SectorEntityToken> waystars) {
        for (SectorEntityToken waystar : waystars) {
            Vector2f loc = waystar.getLocation();
            float core = waystar.getRadius() + FOG_CORE_EXTRA;
            float outer = core + FOG_FRAYED_EXTRA;

            int minI = Math.max(0, (int) ((loc.x - outer - tilesLeft) / tileSize));
            int maxI = Math.min(tiles.length - 1, (int) ((loc.x + outer - tilesLeft) / tileSize));
            int minJ = Math.max(0, (int) ((loc.y - outer - tilesBottom) / tileSize));
            int maxJ = Math.min(tiles[0].length - 1, (int) ((loc.y + outer - tilesBottom) / tileSize));
            for (int i = minI; i <= maxI; i++) {
                for (int j = minJ; j <= maxJ; j++) {
                    float dist = Misc.getDistance(loc.x, loc.y, tilesLeft + (i + 0.5f) * tileSize, tilesBottom + (j + 0.5f) * tileSize);
                    float chance = 1f - (dist - core) / FOG_FRAYED_EXTRA;
                    if (dist <= core || random.nextFloat() < chance) tiles[i][j] = -1;
                }
            }
        }
    }

    protected void collectBlockers() {
        for (StarSystemAPI system : Global.getSector().getStarSystems()) {
            Vector2f loc = system.getLocation();
            systems.add(new Blocker(loc, MIN_SYSTEM_DIST));
            if (system.hasTag(Tags.THEME_CORE) && !system.hasTag(ClusterGenerator.TAG_CLUSTER)) {
                core.add(new Blocker(loc, MIN_CORE_DIST));
            }
        }

        List<Constellation> seen = new ArrayList<Constellation>();
        for (StarSystemAPI system : Global.getSector().getStarSystems()) {
            Constellation constellation = system.getConstellation();
            if (constellation == null || seen.contains(constellation)) continue;
            seen.add(constellation);

            Vector2f center = constellation.getLocation();
            float furthest = 0f;
            for (StarSystemAPI member : constellation.getSystems()) {
                furthest = Math.max(furthest, Misc.getDistance(center, member.getLocation()));
            }
            constellations.add(new Blocker(center, furthest + CONSTELLATION_MARGIN));
        }

        for (Vector2f loc : WayfarerUtils.getSectorData().clusterSystemLocations) {
            clusters.add(new Blocker(loc, MIN_CLUSTER_DIST));
        }
    }

    /**
     * Clouds are drawn 2.5 times the tile size (getTileRenderSize), so they cover the neighbouring tiles' centers and
     * the scattered single empty tiles inside fog don't look clear. A tile only counts as clear if it and its 8
     * neighbours are empty.
     */
    protected void buildTileSums() {
        HyperspaceTerrainPlugin plugin = Misc.getHyperspaceTerrainPlugin();
        tiles = plugin.getTiles();
        tileSize = plugin.getTileSize();
        tilesLeft = plugin.getEntity().getLocation().x - tiles.length * tileSize / 2f;
        tilesBottom = plugin.getEntity().getLocation().y - tiles[0].length * tileSize / 2f;

        clearSums = new int[tiles.length + 1][tiles[0].length + 1];
        emptySums = new int[tiles.length + 1][tiles[0].length + 1];
        for (int i = 0; i < tiles.length; i++) {
            for (int j = 0; j < tiles[0].length; j++) {
                int clear = isClear(i, j) ? 1 : 0;
                int empty = tiles[i][j] < 0 ? 1 : 0;
                clearSums[i + 1][j + 1] = clear + clearSums[i][j + 1] + clearSums[i + 1][j] - clearSums[i][j];
                emptySums[i + 1][j + 1] = empty + emptySums[i][j + 1] + emptySums[i + 1][j] - emptySums[i][j];
            }
        }
    }

    protected boolean isClear(int i, int j) {
        if (i < 1 || j < 1 || i >= tiles.length - 1 || j >= tiles[0].length - 1) return false;
        for (int a = i - 1; a <= i + 1; a++) {
            for (int b = j - 1; b <= j + 1; b++) {
                if (tiles[a][b] >= 0) return false;
            }
        }
        return true;
    }

    protected List<Candidate> collectCandidates() {
        List<Candidate> result = new ArrayList<Candidate>();
        float minX = -w / 2f + EDGE_MARGIN;
        float maxX = w / 2f - EDGE_MARGIN;
        float minY = -h / 2f + EDGE_MARGIN;
        float maxY = h / 2f - EDGE_MARGIN;

        for (float gx = minX; gx <= maxX; gx += GRID_STEP) {
            for (float gy = minY; gy <= maxY; gy += GRID_STEP) {
                float x = Math.min(maxX, gx + random.nextFloat() * GRID_STEP);
                float y = Math.min(maxY, gy + random.nextFloat() * GRID_STEP);
                Vector2f loc = new Vector2f(x, y);

                if (isNearAbyss(loc) || isBlocked(loc, core) || isBlocked(loc, constellations)
                        || isBlocked(loc, systems) || isBlocked(loc, clusters)) {
                    continue;
                }
                float weight = getCloudWeight(getClearFraction(loc.x, loc.y, DENSITY_RADIUS)) * getOpenSpaceFactor(loc) * getLaneFactor(loc);
                if (weight > 0f) result.add(new Candidate(x, y, weight));
            }
        }
        return result;
    }

    protected boolean isNearAbyss(Vector2f loc) {
        if (Misc.getAbyssalDepth(loc) > 0f) return true;
        for (int i = 0; i < ABYSS_RING_POINTS; i++) {
            Vector2f dir = Misc.getUnitVectorAtDegreeAngle(i * 360f / ABYSS_RING_POINTS);
            Vector2f point = new Vector2f(loc.x + dir.x * ABYSS_CLEARANCE, loc.y + dir.y * ABYSS_CLEARANCE);
            if (Misc.getAbyssalDepth(point) > 0f) return true;
        }
        return false;
    }

    protected static boolean isBlocked(Vector2f loc, List<Blocker> blockers) {
        for (Blocker blocker : blockers) {
            float dx = loc.x - blocker.center.x;
            float dy = loc.y - blocker.center.y;
            if (dx * dx + dy * dy < blocker.radius * blocker.radius) return true;
        }
        return false;
    }

    protected float getClearFraction(float x, float y, float radius) {
        return getShare(clearSums, x, y, radius);
    }

    protected float getEmptyFraction(float x, float y, float radius) {
        return getShare(emptySums, x, y, radius);
    }

    /** The share of tiles counted in sums in the square of the given half side around the point. */
    protected float getShare(int[][] sums, float x, float y, float radius) {
        int minI = Math.max(0, (int) ((x - radius - tilesLeft) / tileSize));
        int maxI = Math.min(tiles.length - 1, (int) ((x + radius - tilesLeft) / tileSize));
        int minJ = Math.max(0, (int) ((y - radius - tilesBottom) / tileSize));
        int maxJ = Math.min(tiles[0].length - 1, (int) ((y + radius - tilesBottom) / tileSize));
        if (maxI < minI || maxJ < minJ) return 0f;

        int count = sums[maxI + 1][maxJ + 1] - sums[minI][maxJ + 1] - sums[maxI + 1][minJ] + sums[minI][minJ];
        int total = (maxI - minI + 1) * (maxJ - minJ + 1);
        return (float) count / (float) total;
    }

    protected static float getCloudWeight(float clearFraction) {
        if (clearFraction < MIN_CLEAR) return 0f;
        if (clearFraction < PEAK_LOW) {
            return DEEP_WEIGHT + (1f - DEEP_WEIGHT) * (clearFraction - MIN_CLEAR) / (PEAK_LOW - MIN_CLEAR);
        }
        if (clearFraction <= PEAK_HIGH) return 1f;
        return 1f - (1f - FULLY_CLEAR_WEIGHT) * (clearFraction - PEAK_HIGH) / (1f - PEAK_HIGH);
    }

    protected float getOpenSpaceFactor(Vector2f loc) {
        float best = 0f;
        for (int i = 0; i < OPEN_SPACE_DIRECTIONS; i++) {
            Vector2f dir = Misc.getUnitVectorAtDegreeAngle(i * 360f / OPEN_SPACE_DIRECTIONS);
            best = Math.max(best, getClearFraction(loc.x + dir.x * OPEN_SPACE_DIST, loc.y + dir.y * OPEN_SPACE_DIST, OPEN_SPACE_RADIUS));
        }
        float progress = Math.max(0f, Math.min(1f, (best - OPEN_SPACE_LOW) / (OPEN_SPACE_HIGH - OPEN_SPACE_LOW)));
        return OPEN_SPACE_MIN_FACTOR + (1f - OPEN_SPACE_MIN_FACTOR) * progress;
    }

    protected float getLaneFactor(Vector2f loc) {
        float score = Math.max(getLaneScore(loc, LANE_NARROW_DIST, LANE_NARROW_RADIUS),
                getLaneScore(loc, LANE_WIDE_DIST, LANE_WIDE_RADIUS));
        float progress = Math.max(0f, Math.min(1f, (score - LANE_LOW) / (LANE_HIGH - LANE_LOW)));
        return 1f - (1f - LANE_MIN_FACTOR) * progress;
    }

    protected float getLaneScore(Vector2f loc, float dist, float radius) {
        float best = 0f;
        for (int i = 0; i < LANE_AXES; i++) {
            Vector2f dir = Misc.getUnitVectorAtDegreeAngle(i * 180f / LANE_AXES);
            float fog = 1f - getEmptyFraction(loc.x + dir.x * dist, loc.y + dir.y * dist, radius);
            float oppositeFog = 1f - getEmptyFraction(loc.x - dir.x * dist, loc.y - dir.y * dist, radius);
            best = Math.max(best, Math.min(fog, oppositeFog));
        }
        return best;
    }
}
