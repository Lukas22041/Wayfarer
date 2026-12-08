/*
 * Based on exerelin.world.industry.bonus.BonusGen, Nanoforge and Synchrotron from Nexerelin by Histidine
 * (https://github.com/Histidine91/Nexerelin), used with permission. Changes for Wayfarer are marked with "Wayfarer:"
 * comments.
 * See LICENSE.txt for Nexerelin's MIT license notice.
 */
package wayfarer.procgen.clusters;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.apache.log4j.Logger;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.impl.campaign.ids.Items;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/**
 * Wayfarer: replaces Nexerelin's per-faction bonus seeds with one fixed budget for all clusters together. No AI
 * cores, no pristine nanoforges and no population upsize.
 */
public final class ClusterColonyItems {

    public static final int CORRUPTED_NANOFORGES = 2;
    public static final int SYNCHROTRONS = 1;
    public static final float FLAVOUR_MULT = 2f;

    private static final Logger log = Global.getLogger(ClusterColonyItems.class);

    private ClusterColonyItems() {
    }

    // Wayfarer: Nexerelin also accepts stations, but vanilla's synchrotron needs the no_atmosphere condition, which
    // stations don't have
    public static boolean isSynchrotronApplicable(MarketAPI market) {
        return market.hasCondition(Conditions.NO_ATMOSPHERE);
    }

    public static void distribute(List<ClusterEntity> markets, Random random) {
        Set<ClusterData> clustersWithNanoforge = new LinkedHashSet<ClusterData>();
        for (int i = 0; i < CORRUPTED_NANOFORGES; i++) {
            WeightedRandomPicker<Candidate> picker = new WeightedRandomPicker<Candidate>(random);
            for (ClusterEntity entity : markets) {
                if (clustersWithNanoforge.contains(entity.cluster)) continue;
                for (Industry ind : entity.market.getIndustries()) {
                    if (!ClusterIndustries.HeavyIndustry.HEAVY_INDUSTRY.contains(ind.getId())) continue;
                    if (ind.getSpecialItem() != null) continue;
                    float weight = getNanoforgePriority(ind, entity);
                    if (ClusterFactionConfig.get(entity.market.getFactionId()).nanoforgeFlavour) weight *= FLAVOUR_MULT;
                    picker.add(new Candidate(ind, entity), weight);
                }
            }
            Candidate pick = picker.pick();
            if (pick == null) {
                log.info("Wayfarer: no heavy industry left for a corrupted nanoforge in the clusters");
                break;
            }
            apply(pick, Items.CORRUPTED_NANOFORGE);
            clustersWithNanoforge.add(pick.entity.cluster);
        }

        for (int i = 0; i < SYNCHROTRONS; i++) {
            WeightedRandomPicker<Candidate> picker = new WeightedRandomPicker<Candidate>(random);
            for (ClusterEntity entity : markets) {
                Industry ind = entity.market.getIndustry(Industries.FUELPROD);
                if (ind == null || ind.getSpecialItem() != null) continue;
                if (!isSynchrotronApplicable(entity.market)) continue;
                float weight = getBasePriority(entity);
                if (ClusterFactionConfig.get(entity.market.getFactionId()).synchrotronFlavour) weight *= FLAVOUR_MULT;
                picker.add(new Candidate(ind, entity), weight);
            }
            Candidate pick = picker.pick();
            if (pick == null) {
                log.info("Wayfarer: no fuel production on an airless market or station for a synchrotron in the clusters");
                break;
            }
            apply(pick, Items.SYNCHROTRON);
        }
    }

    protected static float getBasePriority(ClusterEntity entity) {
        return (100 + entity.market.getSize() * 10) / (1 + entity.numBonuses / 2);
    }

    protected static float getNanoforgePriority(Industry ind, ClusterEntity entity) {
        float priority = 100;
        if (ind.getId().equals(Industries.ORBITALWORKS)) priority *= 2;
        if (entity.isHQ) priority += 100;
        return priority;
    }

    // Wayfarer: no defence upgrades after adding a synchrotron (Nexerelin adds heavy batteries and a station tier)
    protected static void apply(Candidate candidate, String itemId) {
        candidate.industry.setSpecialItem(new SpecialItemData(itemId, null));
        candidate.entity.numBonuses += 1;
        candidate.entity.market.reapplyConditions();
        candidate.entity.market.reapplyIndustries();
        log.info("Wayfarer: added " + itemId + " to " + candidate.industry.getId() + " on " + candidate.entity.market.getName());
    }

    protected static class Candidate {
        final Industry industry;
        final ClusterEntity entity;

        Candidate(Industry industry, ClusterEntity entity) {
            this.industry = industry;
            this.entity = entity;
        }
    }
}
