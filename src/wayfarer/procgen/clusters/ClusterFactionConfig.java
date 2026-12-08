/*
 * The values are taken from Nexerelin's data/config/exerelinFactionConfig/*.json by Histidine
 * (https://github.com/Histidine91/Nexerelin), used with permission. Changes for Wayfarer are marked with "Wayfarer:"
 * comments.
 * See LICENSE.txt for Nexerelin's MIT license notice.
 */
package wayfarer.procgen.clusters;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.util.WeightedRandomPicker;

public class ClusterFactionConfig {

    /** The factions that get a capital (HQ) in a cluster. */
    public static final List<String> HQ_FACTIONS = Collections.unmodifiableList(Arrays.asList(
            Factions.HEGEMONY, Factions.TRITACHYON, Factions.DIKTAT, Factions.LUDDIC_CHURCH, Factions.PERSEAN));

    /** Wayfarer: no cluster station goes above tier 2 (battlestation). Index into a station set. */
    public static final int MAX_STATION_INDEX = 1;

    public static class IndustrySeed {
        public final String industryId;
        public final float mult;
        public final boolean roundUp;

        public IndustrySeed(String industryId, float mult, boolean roundUp) {
            this.industryId = industryId;
            this.mult = mult;
            this.roundUp = roundUp;
        }
    }

    public static class StationSet {
        public final List<String> industryIds;
        public final float weight;

        public StationSet(float weight, String... industryIds) {
            this.industryIds = Arrays.asList(industryIds);
            this.weight = weight;
        }
    }

    private static final Map<String, ClusterFactionConfig> CONFIGS = new LinkedHashMap<String, ClusterFactionConfig>();

    private static final StationSet NORMAL = new StationSet(1f, Industries.ORBITALSTATION, Industries.BATTLESTATION);
    private static final StationSet MID = new StationSet(1f, Industries.ORBITALSTATION_MID, Industries.BATTLESTATION_MID);
    private static final StationSet HIGH = new StationSet(1f, Industries.ORBITALSTATION_HIGH, Industries.BATTLESTATION_HIGH);

    static {
        add(new ClusterFactionConfig(Factions.HEGEMONY, 2f, false, false, false, true)
                .seed(Industries.ORBITALWORKS, 0.1f).seed(Industries.FUELPROD, 0.1f).seed(Industries.LIGHTINDUSTRY, 0.1f)
                .stations(NORMAL, 1f).stations(MID, 0.5f));
        add(new ClusterFactionConfig(Factions.TRITACHYON, 0.75f, true, false, true, false)
                .seed(Industries.ORBITALWORKS, 0.1f).seed(Industries.LIGHTINDUSTRY, 0.1f)
                .stations(HIGH, 1f));
        add(new ClusterFactionConfig(Factions.DIKTAT, 0.75f, false, false, true, true)
                .seed(Industries.FUELPROD, 0.2f).seed(Industries.ORBITALWORKS, 0.1f)
                .stations(NORMAL, 0.5f).stations(MID, 1f).stations(HIGH, 0.5f));
        add(new ClusterFactionConfig(Factions.LUDDIC_CHURCH, 1f, false, false, true, false)
                .seed(Industries.HEAVYINDUSTRY, 0.05f).seed(Industries.LIGHTINDUSTRY, 0.2f)
                .spawnMult("heavyindustry", 0f).spawnMult("fuelproduction", 0f)
                .stations(NORMAL, 1f));
        add(new ClusterFactionConfig(Factions.PERSEAN, 1.6f, false, false, false, false)
                .seed(Industries.ORBITALWORKS, 0.1f).seed(Industries.FUELPROD, 0.1f).seed(Industries.LIGHTINDUSTRY, 0.1f)
                .stations(NORMAL, 0.5f).stations(MID, 1f).stations(HIGH, 0.5f));
        // Wayfarer: no free ports for the Path, as in vanilla (Nexerelin makes them free ports)
        add(new ClusterFactionConfig(Factions.LUDDIC_PATH, 0.5f, false, true, false, false)
                .seed(Industries.LIGHTINDUSTRY, 0.1f)
                .spawnMult("heavyindustry", 0f).spawnMult("fuelproduction", 0f)
                .stations(NORMAL, 1f));
        add(new ClusterFactionConfig(Factions.PIRATES, 1f, true, true, false, false)
                .seed(Industries.ORBITALWORKS, 0.05f).seed(Industries.FUELPROD, 0.05f, false)
                .stations(NORMAL, 1f));
        add(new ClusterFactionConfig(Factions.INDEPENDENT, 2f, false, false, true, false)
                .seed(Industries.FUELPROD, 0.05f, false).seed(Industries.HEAVYINDUSTRY, 0.05f).seed(Industries.LIGHTINDUSTRY, 0.05f, false)
                .stations(NORMAL, 0.5f).stations(MID, 1f).stations(HIGH, 0.5f));
    }

    public final String factionId;
    public final float marketSpawnWeight;
    public final boolean freePort;
    public final boolean pirate;
    /** Wayfarer: replaces Nexerelin's bonusSeeds. Doubles the weight for the cluster-wide item budget. */
    public final boolean nanoforgeFlavour;
    public final boolean synchrotronFlavour;
    public final List<IndustrySeed> industrySeeds = new ArrayList<IndustrySeed>();
    public final Map<String, Float> industrySpawnMults = new LinkedHashMap<String, Float>();
    public final List<StationSet> stationSets = new ArrayList<StationSet>();
    private final List<Float> stationWeights = new ArrayList<Float>();

    public ClusterFactionConfig(String factionId, float marketSpawnWeight, boolean freePort, boolean pirate,
                                boolean nanoforgeFlavour, boolean synchrotronFlavour) {
        this.factionId = factionId;
        this.marketSpawnWeight = marketSpawnWeight;
        this.freePort = freePort;
        this.pirate = pirate;
        this.nanoforgeFlavour = nanoforgeFlavour;
        this.synchrotronFlavour = synchrotronFlavour;
    }

    private static void add(ClusterFactionConfig config) {
        CONFIGS.put(config.factionId, config);
    }

    private ClusterFactionConfig seed(String industryId, float mult) {
        return seed(industryId, mult, true);
    }

    private ClusterFactionConfig seed(String industryId, float mult, boolean roundUp) {
        industrySeeds.add(new IndustrySeed(industryId, mult, roundUp));
        return this;
    }

    private ClusterFactionConfig spawnMult(String industryClassId, float mult) {
        industrySpawnMults.put(industryClassId, mult);
        return this;
    }

    private ClusterFactionConfig stations(StationSet set, float weight) {
        stationSets.add(set);
        stationWeights.add(weight);
        return this;
    }

    public static ClusterFactionConfig get(String factionId) {
        ClusterFactionConfig config = CONFIGS.get(factionId);
        if (config == null) throw new RuntimeException("Wayfarer: no cluster faction config for " + factionId);
        return config;
    }

    public static List<String> getAllFactionIds() {
        return new ArrayList<String>(CONFIGS.keySet());
    }

    public float getIndustrySpawnMult(String industryClassId) {
        Float mult = industrySpawnMults.get(industryClassId);
        return mult == null ? 1f : mult;
    }

    public String getRandomDefenceStation(Random random, int index) {
        WeightedRandomPicker<StationSet> picker = new WeightedRandomPicker<StationSet>(random);
        for (int i = 0; i < stationSets.size(); i++) {
            picker.add(stationSets.get(i), stationWeights.get(i));
        }
        StationSet set = picker.pick();
        if (set == null) return null;
        index = Math.max(0, Math.min(index, Math.min(MAX_STATION_INDEX, set.industryIds.size() - 1)));
        return set.industryIds.get(index);
    }
}
