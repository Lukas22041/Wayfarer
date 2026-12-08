package wayfarer.navigation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.impl.campaign.terrain.HyperspaceTerrainPlugin;
import com.fs.starfarer.api.util.Misc;

/**
 * Travel cost of hyperspace on a coarse grid, and routes across it. Cells are TILES_PER_CELL x TILES_PER_CELL cloud
 * tiles; a cell costs 1 when clear, up to CLOUD_COST when fully clouded. Part of the cost comes from the clouds around
 * the cell, which keeps routes in the middle of lanes instead of on their edges.
 *
 * Around waystar coronas travel is a bit cheaper, so routes tend to pass by them; the coronas themselves get no discount,
 * so routes skim their edge instead of crossing the centre.
 *
 * The cloud shares are re-read a few rows at a time, so clouds changed later on (by mods) are picked up.
 */
public class HyperspaceNavGrid {

    public static final int TILES_PER_CELL = 4;
    public static final float CLOUD_COST = 1.75f;
    public static final float CLEARANCE_WEIGHT = 0.4f;
    public static final int CLEARANCE_RADIUS = 1;
    /** Added per unit of abyssal depth. */
    public static final float ABYSS_COST = 3f;
    /** A full pass over the map takes about 18 seconds of campaign time, roughly 2 days. */
    public static final float REFRESH_ROWS_PER_SECOND = 10f;
    /** Searches that expand more cells give up, and the fleet flies straight. */
    public static final int MAX_EXPANSIONS = 30000;
    /** Longest leg between two waypoints, so routes keep following long curved lanes. */
    public static final float MAX_LEG = 4000f;
    /** Routes that aren't at least this much cheaper than the straight line aren't used. */
    public static final float MIN_SAVING = 0.02f;
    public static final int PLANS_PER_FRAME = 6;
    /** Cost multiplier right at a corona's edge, fading out towards WAYSTAR_PULL_RANGE from the waystar. */
    public static final float WAYSTAR_COST_MULT = 0.9f;
    public static final float WAYSTAR_PULL_RANGE = 5000f;
    public static final int MAX_LEG_ROUTES = 1024;
    /** Lowest possible cell cost, for the search's estimate. */
    private static final float MIN_COST = WAYSTAR_COST_MULT;

    private static final float SQRT2 = (float) Math.sqrt(2);
    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1};
    private static final int[] DY = {0, 0, 1, -1, 1, -1, 1, -1};

    private final HyperspaceTerrainPlugin terrain;
    private final int width;
    private final int height;
    private final float cellSize;
    private final float originX;
    private final float originY;

    private final float[] cloudShare;
    private final float[] abyssDepth;
    private final float[] waystarMult;
    private final float[] cost;
    private int waystarCount = -1;

    private record LegKey(float startX, float startY, float endX, float endY) {
    }

    /** Marks a leg the straight line is good enough for. */
    private static final Object NO_ROUTE = new Object();

    /**
     * Routes between fixed points, like the legs of the route manager's routes, so the spawn check, the spawn placement
     * and the debug view all use the same one. Cleared when a refresh pass found changed clouds, or waystars change.
     */
    private final Map<LegKey, Object> legRoutes = new LinkedHashMap<LegKey, Object>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<LegKey, Object> eldest) {
            return size() > MAX_LEG_ROUTES;
        }
    };

    private float refreshProgress;
    private int refreshRow;
    private boolean cloudsChanged;
    private int plansLeft = PLANS_PER_FRAME;

    private final float[] g;
    private final int[] parent;
    private final int[] seen;
    private final boolean[] closed;
    private int searchId;
    private int[] heapNodes = new int[1024];
    private float[] heapKeys = new float[1024];
    private int heapSize;

    public HyperspaceNavGrid(HyperspaceTerrainPlugin terrain, Vector2f center) {
        this.terrain = terrain;
        int[][] tiles = terrain.getTiles();
        float tileSize = terrain.getTileSize();
        width = (tiles.length + TILES_PER_CELL - 1) / TILES_PER_CELL;
        height = (tiles[0].length + TILES_PER_CELL - 1) / TILES_PER_CELL;
        cellSize = tileSize * TILES_PER_CELL;
        originX = center.x - tiles.length * tileSize / 2f;
        originY = center.y - tiles[0].length * tileSize / 2f;

        int cells = width * height;
        cloudShare = new float[cells];
        abyssDepth = new float[cells];
        waystarMult = new float[cells];
        Arrays.fill(waystarMult, 1f);
        cost = new float[cells];
        g = new float[cells];
        parent = new int[cells];
        seen = new int[cells];
        closed = new boolean[cells];

        Vector2f point = new Vector2f();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                point.set(originX + (x + 0.5f) * cellSize, originY + (y + 0.5f) * cellSize);
                abyssDepth[y * width + x] = terrain.getAbyssalDepth(point);
            }
            readCloudShares(y);
        }
        updateCosts(0, height - 1);
        cloudsChanged = false;
    }

    /** Called once per frame of hyperspace. */
    public void advance(float amount) {
        plansLeft = PLANS_PER_FRAME;
        refreshProgress += amount * REFRESH_ROWS_PER_SECOND;
        int rows = Math.min(height, (int) refreshProgress);
        if (rows <= 0) return;
        refreshProgress -= rows;
        for (int i = 0; i < rows; i++) {
            int row = refreshRow;
            readCloudShares(row);
            updateCosts(row - CLEARANCE_RADIUS, row + CLEARANCE_RADIUS);
            refreshRow = (refreshRow + 1) % height;
            if (refreshRow == 0 && cloudsChanged) {
                legRoutes.clear();
                cloudsChanged = false;
            }
        }
    }

    public boolean isLegRouteKnown(Vector2f start, Vector2f end) {
        return legRoutes.containsKey(new LegKey(start.x, start.y, end.x, end.y));
    }

    /**
     * The shared route between two fixed points, worked out on first use, or null if the straight line is about as good.
     * Its offsets are seeded from the points, so every user gets the same route.
     */
    public FleetRoute getLegRoute(Vector2f start, Vector2f end) {
        LegKey key = new LegKey(start.x, start.y, end.x, end.y);
        Object cached = legRoutes.get(key);
        if (cached == null) {
            List<Vector2f> waypoints = findRoute(start, end);
            cached = waypoints != null ? new FleetRoute(this, waypoints, key.hashCode()) : NO_ROUTE;
            legRoutes.put(key, cached);
        }
        return cached instanceof FleetRoute route ? route : null;
    }

    /** How many waystars setWaystars was last given, -1 before the first call. */
    public int getWaystarCount() {
        return waystarCount;
    }

    public void setWaystars(List<Vector2f> centers, List<Float> coronaRadii) {
        Arrays.fill(waystarMult, 1f);
        for (int i = 0; i < centers.size(); i++) {
            Vector2f center = centers.get(i);
            float corona = coronaRadii.get(i);
            int minX = Math.max(0, (int) ((center.x - WAYSTAR_PULL_RANGE - originX) / cellSize));
            int maxX = Math.min(width - 1, (int) ((center.x + WAYSTAR_PULL_RANGE - originX) / cellSize));
            int minY = Math.max(0, (int) ((center.y - WAYSTAR_PULL_RANGE - originY) / cellSize));
            int maxY = Math.min(height - 1, (int) ((center.y + WAYSTAR_PULL_RANGE - originY) / cellSize));
            for (int y = minY; y <= maxY; y++) {
                for (int x = minX; x <= maxX; x++) {
                    float distance = Misc.getDistance(originX + (x + 0.5f) * cellSize, originY + (y + 0.5f) * cellSize, center.x, center.y);
                    if (distance < corona || distance > WAYSTAR_PULL_RANGE) continue;
                    float fade = (distance - corona) / (WAYSTAR_PULL_RANGE - corona);
                    float mult = 1f - (1f - WAYSTAR_COST_MULT) * (1f - fade);
                    int index = y * width + x;
                    waystarMult[index] = Math.min(waystarMult[index], mult);
                }
            }
        }
        waystarCount = centers.size();
        updateCosts(0, height - 1);
        legRoutes.clear();
    }

    /** Limits how many routes are searched per frame. */
    public boolean tryUsePlan() {
        if (plansLeft <= 0) return false;
        plansLeft--;
        return true;
    }

    private void readCloudShares(int y) {
        int[][] tiles = terrain.getTiles();
        int tilesWide = tiles.length;
        int tilesHigh = tiles[0].length;
        for (int x = 0; x < width; x++) {
            int clouds = 0;
            int total = 0;
            int maxI = Math.min(tilesWide, (x + 1) * TILES_PER_CELL);
            int maxJ = Math.min(tilesHigh, (y + 1) * TILES_PER_CELL);
            for (int i = x * TILES_PER_CELL; i < maxI; i++) {
                int[] column = tiles[i];
                for (int j = y * TILES_PER_CELL; j < maxJ; j++) {
                    if (column[j] >= 0) clouds++;
                    total++;
                }
            }
            float share = total > 0 ? clouds / (float) total : 0f;
            if (share != cloudShare[y * width + x]) cloudsChanged = true;
            cloudShare[y * width + x] = share;
        }
    }

    private void updateCosts(int fromRow, int toRow) {
        fromRow = Math.max(0, fromRow);
        toRow = Math.min(height - 1, toRow);
        for (int y = fromRow; y <= toRow; y++) {
            for (int x = 0; x < width; x++) {
                float around = 0f;
                int count = 0;
                for (int yy = Math.max(0, y - CLEARANCE_RADIUS); yy <= Math.min(height - 1, y + CLEARANCE_RADIUS); yy++) {
                    for (int xx = Math.max(0, x - CLEARANCE_RADIUS); xx <= Math.min(width - 1, x + CLEARANCE_RADIUS); xx++) {
                        around += cloudShare[yy * width + xx];
                        count++;
                    }
                }
                int index = y * width + x;
                float clouds = (1f - CLEARANCE_WEIGHT) * cloudShare[index] + CLEARANCE_WEIGHT * around / count;
                cost[index] = (1f + (CLOUD_COST - 1f) * clouds + ABYSS_COST * abyssDepth[index]) * waystarMult[index];
            }
        }
    }

    public float getCostAt(Vector2f point) {
        return cost[getCell(point.x, point.y)];
    }

    private int getCell(float worldX, float worldY) {
        int x = (int) ((worldX - originX) / cellSize);
        int y = (int) ((worldY - originY) / cellSize);
        x = Math.max(0, Math.min(width - 1, x));
        y = Math.max(0, Math.min(height - 1, y));
        return y * width + x;
    }

    /** Travel cost of the straight line, in world units weighted by the cost of the cells it crosses. */
    public float getLineCost(Vector2f from, Vector2f to) {
        float length = Misc.getDistance(from, to);
        int samples = Math.max(1, (int) (length / (cellSize / 3f)));
        float total = 0f;
        for (int i = 0; i < samples; i++) {
            float f = (i + 0.5f) / samples;
            total += cost[getCell(from.x + (to.x - from.x) * f, from.y + (to.y - from.y) * f)];
        }
        return total / samples * length;
    }

    /**
     * Waypoints from start to end, both included, with straight legs of at most MAX_LEG. Null if the straight line is
     * about as good, or the search gave up.
     */
    public List<Vector2f> findRoute(Vector2f start, Vector2f end) {
        int startCell = getCell(start.x, start.y);
        int endCell = getCell(end.x, end.y);
        if (startCell == endCell) return null;

        List<Integer> cells = search(startCell, endCell);
        if (cells == null) return null;

        List<Vector2f> points = new ArrayList<Vector2f>(cells.size());
        points.add(new Vector2f(start));
        for (int i = 1; i < cells.size() - 1; i++) {
            int cell = cells.get(i);
            points.add(new Vector2f(originX + (cell % width + 0.5f) * cellSize, originY + (cell / width + 0.5f) * cellSize));
        }
        points.add(new Vector2f(end));

        List<Vector2f> route = pull(points);
        float routeCost = 0f;
        for (int i = 0; i < route.size() - 1; i++) routeCost += getLineCost(route.get(i), route.get(i + 1));
        if (routeCost > getLineCost(start, end) * (1f - MIN_SAVING)) return null;
        return route;
    }

    /** Drops every point the straight leg past it isn't more expensive without. */
    private List<Vector2f> pull(List<Vector2f> points) {
        float[] costSoFar = new float[points.size()];
        for (int i = 1; i < points.size(); i++) {
            costSoFar[i] = costSoFar[i - 1] + getLineCost(points.get(i - 1), points.get(i));
        }

        List<Vector2f> result = new ArrayList<Vector2f>();
        result.add(points.get(0));
        int i = 0;
        int last = points.size() - 1;
        while (i < last) {
            int farthest = i + 1;
            while (farthest < last && Misc.getDistance(points.get(i), points.get(farthest + 1)) <= MAX_LEG) farthest++;

            int next = i + 1;
            for (int j = farthest; j > i + 1; j--) {
                if (getLineCost(points.get(i), points.get(j)) <= (costSoFar[j] - costSoFar[i]) * 1.001f) {
                    next = j;
                    break;
                }
            }
            result.add(points.get(next));
            i = next;
        }
        return result;
    }

    private List<Integer> search(int startCell, int endCell) {
        searchId++;
        heapSize = 0;
        int endX = endCell % width;
        int endY = endCell / width;

        visit(startCell, 0f, -1);
        push(startCell, heuristic(startCell, endX, endY));

        int expansions = 0;
        boolean found = false;
        while (heapSize > 0) {
            int current = pop();
            if (closed[current]) continue;
            closed[current] = true;
            if (current == endCell) {
                found = true;
                break;
            }
            if (++expansions > MAX_EXPANSIONS) break;

            int x = current % width;
            int y = current / width;
            for (int k = 0; k < 8; k++) {
                int nx = x + DX[k];
                int ny = y + DY[k];
                if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue;
                int next = ny * width + nx;
                if (seen[next] == searchId && closed[next]) continue;

                float step = (cost[current] + cost[next]) * 0.5f * (k >= 4 ? SQRT2 : 1f);
                float score = g[current] + step;
                if (seen[next] != searchId || score < g[next]) {
                    visit(next, score, current);
                    push(next, score + heuristic(next, endX, endY));
                }
            }
        }
        if (!found) return null;

        List<Integer> cells = new ArrayList<Integer>();
        for (int cell = endCell; cell != -1; cell = parent[cell]) cells.add(0, cell);
        return cells;
    }

    private void visit(int cell, float score, int from) {
        if (seen[cell] != searchId) {
            seen[cell] = searchId;
            closed[cell] = false;
        }
        g[cell] = score;
        parent[cell] = from;
    }

    /** Octile distance at the lowest cell cost, so it never overestimates. */
    private float heuristic(int cell, int endX, int endY) {
        int dx = Math.abs(cell % width - endX);
        int dy = Math.abs(cell / width - endY);
        return (Math.max(dx, dy) + (SQRT2 - 1f) * Math.min(dx, dy)) * MIN_COST;
    }

    private void push(int node, float key) {
        if (heapSize == heapNodes.length) {
            heapNodes = Arrays.copyOf(heapNodes, heapSize * 2);
            heapKeys = Arrays.copyOf(heapKeys, heapSize * 2);
        }
        int i = heapSize++;
        while (i > 0) {
            int up = (i - 1) / 2;
            if (heapKeys[up] <= key) break;
            heapNodes[i] = heapNodes[up];
            heapKeys[i] = heapKeys[up];
            i = up;
        }
        heapNodes[i] = node;
        heapKeys[i] = key;
    }

    private int pop() {
        int result = heapNodes[0];
        heapSize--;
        if (heapSize == 0) return result;
        int node = heapNodes[heapSize];
        float key = heapKeys[heapSize];
        int i = 0;
        while (true) {
            int child = i * 2 + 1;
            if (child >= heapSize) break;
            if (child + 1 < heapSize && heapKeys[child + 1] < heapKeys[child]) child++;
            if (heapKeys[child] >= key) break;
            heapNodes[i] = heapNodes[child];
            heapKeys[i] = heapKeys[child];
            i = child;
        }
        heapNodes[i] = node;
        heapKeys[i] = key;
        return result;
    }
}
