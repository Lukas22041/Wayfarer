package wayfarer.procgen.clusters;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.apache.log4j.Logger;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.procgen.Constellation;
import com.fs.starfarer.api.impl.campaign.procgen.NameGenData;
import com.fs.starfarer.api.impl.campaign.procgen.NebulaEditor;
import com.fs.starfarer.api.impl.campaign.procgen.ProcgenUsedNames;
import com.fs.starfarer.api.impl.campaign.procgen.StarAge;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator.CustomConstellationParams;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

import wayfarer.WayfarerUtils;

/**
 * Clusters: small groups of populated systems out in the larger sector, generated from a copy of Nexerelin's random
 * sector code. {@link #generateSystems} runs before vanilla procgen places its constellations (so the existing
 * blotOut reserves space around the clusters), {@link #populate} after the themes.
 */
public class ClusterGenerator {

    public static final String TAG_CLUSTER = "theme_core_cluster";
    /** The same label at different angles (data/config/custom_entities.json). */
    public static final List<String> LABEL_TYPES = Arrays.asList(
            "wayfarer_cluster_label_left", "wayfarer_cluster_label_slight_left",
            "wayfarer_cluster_label_slight_right", "wayfarer_cluster_label_right");

    public static final int CLUSTER_COUNT = 3;
    public static final int MIN_SYSTEMS = 4;
    public static final int MAX_SYSTEMS = 6;
    public static final float PATH_WEIGHT_WITH_CHURCH = 3f;
    /**
     * Pirate markets are low-security trade stops for players, so at least this many clusters get them. It's a fallback:
     * most of the time the per-system rolls in ClusterPopulator already place enough.
     */
    public static final int MIN_CLUSTERS_WITH_PIRATES = 2;

    private static final Logger log = Global.getLogger(ClusterGenerator.class);

    protected final Random random = StarSystemGenerator.random;
    protected final List<ClusterData> clusters = new ArrayList<ClusterData>();

    public List<ClusterData> getClusters() {
        return clusters;
    }

    public void generateSystems(float w, float h, StarAge sectorAge) {
        ClusterPlacement placement = new ClusterPlacement(random, w, h);
        List<ClusterPlacement.Placement> placements = placement.pick(CLUSTER_COUNT);
        ClusterThemeHelper themeHelper = new ClusterThemeHelper();

        for (int i = 0; i < placements.size(); i++) {
            ClusterPlacement.Placement p = placements.get(i);
            ClusterData cluster = new ClusterData(i, p.angle, p.location);

            StarAge age = sectorAge;
            if (age == null || age == StarAge.ANY) {
                WeightedRandomPicker<StarAge> agePicker = new WeightedRandomPicker<StarAge>(random);
                agePicker.add(StarAge.YOUNG);
                agePicker.add(StarAge.AVERAGE);
                agePicker.add(StarAge.OLD);
                age = agePicker.pick();
            }

            CustomConstellationParams params = new CustomConstellationParams(age);
            params.numStars = MIN_SYSTEMS + random.nextInt(MAX_SYSTEMS - MIN_SYSTEMS + 1);
            params.location = p.location;
            ProcgenUsedNames.NamePick name = pickClusterName();
            params.name = name.nameWithRomanSuffixIfAny;
            params.secondaryName = name.secondaryWithRomanSuffixIfAny;

            Constellation c = new ClusterSystemGenerator(params).generate();
            cluster.constellation = c;
            cluster.systems.addAll(c.getSystems());
            cluster.name = c.getName() + " Cluster";

            if (cluster.systems.size() < MIN_SYSTEMS) {
                log.warn("Wayfarer: cluster " + cluster.name + " only got " + cluster.systems.size() + " systems");
            }

            themeHelper.populate(c);
            clusters.add(cluster);
        }
    }

    // =========================================================================
    // hyperspace lanes

    /** Where a cluster's lane to the core ends, measured from the core center (core systems reach about 5-8 LY). */
    public static final float CORE_LANE_END_DIST = 7f * ClusterPlacement.LY;
    /** How far a lane bows out from the straight line, as a fraction of its length. */
    public static final float LANE_MIN_BULGE = 0.1f;
    public static final float LANE_MAX_BULGE = 0.2f;
    public static final float LANE_MIN_WIDTH = 1600f;
    public static final float LANE_MAX_WIDTH = 2200f;
    /** Tiles whose noise is above this are cleared (vanilla's random arcs use 0-0.5, lower clears more). */
    public static final float LANE_CLEAR_THRESHOLD = 0.1f;
    /** A wider, patchier band around each lane, so its edges fade out like vanilla's carving. */
    public static final float LANE_EDGE_WIDTH_MULT = 1.4f;
    public static final float LANE_EDGE_CLEAR_THRESHOLD = 0.4f;

    /**
     * Clears curved lanes through the hyperspace clouds: one from every cluster to the edge of the core worlds, and
     * one between the two closest clusters, bowing away from the core. Run after vanilla's nebula carving.
     */
    public void carveLanes(NebulaEditor editor) {
        Vector2f core = ClusterPlacement.findCoreCenter();
        for (ClusterData cluster : clusters) {
            Vector2f from = getLaneEnd(cluster);
            Vector2f dir = Misc.getUnitVector(core, from);
            Vector2f to = new Vector2f(core.x + dir.x * CORE_LANE_END_DIST, core.y + dir.y * CORE_LANE_END_DIST);
            carveArc(editor, from, to, random.nextBoolean() ? 1f : -1f);
        }

        ClusterData closestA = null;
        ClusterData closestB = null;
        float minDist = Float.MAX_VALUE;
        for (int i = 0; i < clusters.size(); i++) {
            for (int j = i + 1; j < clusters.size(); j++) {
                float dist = Misc.getDistance(clusters.get(i).constellation.getLocation(), clusters.get(j).constellation.getLocation());
                if (dist < minDist) {
                    minDist = dist;
                    closestA = clusters.get(i);
                    closestB = clusters.get(j);
                }
            }
        }
        if (closestA == null) return;

        Vector2f from = getLaneEnd(closestA);
        Vector2f to = getLaneEnd(closestB);
        Vector2f mid = new Vector2f((from.x + to.x) / 2f, (from.y + to.y) / 2f);
        Vector2f normal = getNormal(from, to);
        Vector2f bulgeSide = new Vector2f(mid.x + normal.x * 1000f, mid.y + normal.y * 1000f);
        float side = Misc.getDistance(bulgeSide, core) > Misc.getDistance(mid, core) ? 1f : -1f;
        carveArc(editor, from, to, side);
    }

    /**
     * The system closest to the cluster's center. The center itself (the systems' average position) can fall between
     * systems in a spread out cluster, so a lane ending there looked like it stopped at the cluster's edge.
     */
    protected Vector2f getLaneEnd(ClusterData cluster) {
        Vector2f center = cluster.constellation.getLocation();
        StarSystemAPI closest = null;
        for (StarSystemAPI system : cluster.systems) {
            if (closest == null || Misc.getDistance(system.getLocation(), center) < Misc.getDistance(closest.getLocation(), center)) {
                closest = system;
            }
        }
        return closest == null ? center : new Vector2f(closest.getLocation());
    }

    /** Clears a circular arc from one point to another that bows out to the given side (+1 or -1) of the line. */
    protected void carveArc(NebulaEditor editor, Vector2f from, Vector2f to, float side) {
        float chord = Misc.getDistance(from, to);
        if (chord <= 0f) return;
        float sagitta = chord * (LANE_MIN_BULGE + (LANE_MAX_BULGE - LANE_MIN_BULGE) * random.nextFloat());
        float radius = (chord * chord / 4f + sagitta * sagitta) / (2f * sagitta);

        Vector2f normal = getNormal(from, to);
        normal.scale(side);
        Vector2f center = new Vector2f((from.x + to.x) / 2f - normal.x * (radius - sagitta),
                (from.y + to.y) / 2f - normal.y * (radius - sagitta));

        float startAngle = Misc.getAngleInDegrees(center, from);
        float span = ((Misc.getAngleInDegrees(center, to) - startAngle) % 360f + 360f) % 360f;
        if (span > 180f) {
            startAngle = Misc.getAngleInDegrees(center, to);
            span = 360f - span;
        }

        float width = LANE_MIN_WIDTH + (LANE_MAX_WIDTH - LANE_MIN_WIDTH) * random.nextFloat();
        editor.clearArc(center.x, center.y, radius - width / 2f, radius + width / 2f,
                startAngle, startAngle + span, LANE_CLEAR_THRESHOLD);
        float edgeWidth = width * LANE_EDGE_WIDTH_MULT;
        editor.clearArc(center.x, center.y, radius - edgeWidth / 2f, radius + edgeWidth / 2f,
                startAngle, startAngle + span, LANE_EDGE_CLEAR_THRESHOLD);
    }

    /** The unit vector 90 degrees counterclockwise from the direction from one point to the other. */
    protected static Vector2f getNormal(Vector2f from, Vector2f to) {
        Vector2f dir = Misc.getUnitVector(from, to);
        return new Vector2f(-dir.y, dir.x);
    }

    public static final int MAX_NAME_TRIES = 50;

    /**
     * A constellation name of one word (no spaces or hyphens), so cluster names are easy to remember. NameAssigner marks
     * it used when the constellation is named.
     */
    protected ProcgenUsedNames.NamePick pickClusterName() {
        ProcgenUsedNames.NamePick pick = null;
        for (int tries = 0; tries < MAX_NAME_TRIES; tries++) {
            pick = ProcgenUsedNames.pickName(NameGenData.TAG_CONSTELLATION, null, null);
            if (!ClusterSystemGenerator.isMultiWord(pick.nameWithRomanSuffixIfAny)) return pick;
        }
        log.warn("Wayfarer: found no one-word cluster name, using " + pick.nameWithRomanSuffixIfAny);
        return pick;
    }

    public void populate() {
        assignFactions();

        ClusterMarketBuilder builder = new ClusterMarketBuilder(random);
        ClusterThemeHelper themeHelper = new ClusterThemeHelper();
        Set<String> usedStationNames = new LinkedHashSet<String>();

        // Pirates come from the per-system rolls; a cluster only gets a forced pirate market when the remaining clusters
        // couldn't reach MIN_CLUSTERS_WITH_PIRATES otherwise.
        int clustersWithPirates = 0;
        for (int i = 0; i < clusters.size(); i++) {
            int clustersLeft = clusters.size() - i - 1;
            boolean forcePirates = clustersWithPirates + clustersLeft < MIN_CLUSTERS_WITH_PIRATES;
            ClusterPopulator populator = new ClusterPopulator(clusters.get(i), builder, themeHelper, usedStationNames);
            populator.populate(forcePirates);
            if (populator.hasPirates()) clustersWithPirates++;
        }

        builder.addPrimaryIndustriesToMarkets();
        for (String factionId : ClusterFactionConfig.getAllFactionIds()) {
            builder.addKeyIndustriesForFaction(factionId);
        }
        builder.addFurtherIndustriesToMarkets();
        ClusterColonyItems.distribute(builder.getMarkets(), random);
        builder.addSubmarkets();

        for (ClusterData cluster : clusters) {
            themeHelper.addMiscThemeObjects(cluster.systems);
            tagSystems(cluster);
            addLabel(cluster);
        }

        logResults(builder);
    }

    /**
     * Deals the major factions' capitals over the clusters (one cluster gets 1, the others 2) and decides which
     * factions get a share of each cluster. Independents can be in every cluster, the Luddic Path in one (preferably
     * the one with the Church), pirates come in through the pirate pass (guaranteed in MIN_CLUSTERS_WITH_PIRATES).
     */
    protected void assignFactions() {
        List<String> majors = new ArrayList<String>(ClusterFactionConfig.HQ_FACTIONS);
        Collections.shuffle(majors, random);

        int oneHqCluster = random.nextInt(clusters.size());
        int next = 0;
        for (int i = 0; i < clusters.size(); i++) {
            int count = i == oneHqCluster ? 1 : 2;
            for (int j = 0; j < count && next < majors.size(); j++) {
                clusters.get(i).hqFactions.add(majors.get(next++));
            }
        }
        // only happens with a different cluster count
        for (int i = 0; next < majors.size(); i = (i + 1) % clusters.size()) {
            clusters.get(i).hqFactions.add(majors.get(next++));
        }

        WeightedRandomPicker<ClusterData> pathPicker = new WeightedRandomPicker<ClusterData>(random);
        for (ClusterData cluster : clusters) {
            pathPicker.add(cluster, cluster.hqFactions.contains(Factions.LUDDIC_CHURCH) ? PATH_WEIGHT_WITH_CHURCH : 1f);
        }
        ClusterData pathCluster = pathPicker.pick();

        for (ClusterData cluster : clusters) {
            // independents last: they only settle next to factions already placed (ClusterPopulator)
            cluster.shareFactions.addAll(cluster.hqFactions);
            if (cluster == pathCluster) cluster.shareFactions.add(Factions.LUDDIC_PATH);
            cluster.shareFactions.add(Factions.INDEPENDENT);
        }
    }

    protected void tagSystems(ClusterData cluster) {
        for (StarSystemAPI system : cluster.systems) {
            system.addTag(Tags.THEME_CORE);
            system.addTag(TAG_CLUSTER);
            WayfarerUtils.getSectorData().clusterSystemLocations.add(new Vector2f(system.getLocation()));
            if (Misc.getMarketsInLocation(system).isEmpty()) system.addTag(Tags.THEME_CORE_UNPOPULATED);
        }
    }

    /**
     * Adds the cluster's map label, rotated a little, and detaches its systems from the constellation: the map adds
     * its own small label for every constellation of more than one system, which would sit right under ours.
     * Only done now, after the systems got their names (NameAssigner reads the constellation).
     */
    protected void addLabel(ClusterData cluster) {
        Vector2f center = cluster.constellation.getLocation();
        String type = LABEL_TYPES.get(random.nextInt(LABEL_TYPES.size()));
        SectorEntityToken label = Global.getSector().getHyperspace().addCustomEntity(
                "wayfarer_cluster_label_" + cluster.index, cluster.name, type, null);
        label.setFixedLocation(center.x, center.y);

        for (StarSystemAPI system : cluster.systems) {
            system.setConstellation(null);
        }
    }

    protected void logResults(ClusterMarketBuilder builder) {
        StringBuilder text = new StringBuilder("Wayfarer clusters:\n");
        Map<String, Integer> totalByFaction = new LinkedHashMap<String, Integer>();
        int sizePoints = 0;

        for (ClusterData cluster : clusters) {
            Map<String, Integer> byFaction = new LinkedHashMap<String, Integer>();
            for (ClusterEntity entity : cluster.markets) {
                String factionId = entity.market.getFactionId();
                byFaction.put(factionId, (byFaction.containsKey(factionId) ? byFaction.get(factionId) : 0) + 1);
                totalByFaction.put(factionId, (totalByFaction.containsKey(factionId) ? totalByFaction.get(factionId) : 0) + 1);
                sizePoints += entity.market.getSize();
            }
            text.append(String.format("  %s (%.0f degrees from the core, at %.0f, %.0f): %d systems, %d markets, capitals %s, %s%n",
                    cluster.name, ((cluster.angle % 360f) + 360f) % 360f, cluster.location.x, cluster.location.y, cluster.systems.size(),
                    cluster.markets.size(), cluster.hqFactions, byFaction));
        }

        text.append("  Markets per faction: ").append(totalByFaction).append(", total size points ").append(sizePoints);
        log.info(text.toString());

        for (String factionId : ClusterFactionConfig.getAllFactionIds()) {
            if (!totalByFaction.containsKey(factionId)) {
                log.warn("Wayfarer: faction " + factionId + " has no market in any cluster");
            }
        }
    }
}
