/*
 * Based on exerelin.world.industry.IndustryClassGen and its subclasses (Farming, Mining, TechMining, Refining,
 * LightIndustry, HeavyIndustry, FuelProduction, NullIndustry, Commerce, Waystation, Cryosanctum, MilitaryBase) from
 * Nexerelin by Histidine (https://github.com/Histidine91/Nexerelin), used with permission. The priorities and ids
 * come from Nexerelin's data/config/exerelin/industryClassDefs.csv. Changes for Wayfarer are marked with "Wayfarer:"
 * comments. Across all classes: mod-specific industries (AotD, Shadowyards) and the branches for colonies built after
 * the start (EconomyInfoHelper, the construction queue) are removed, since clusters are only generated at the start.
 * See LICENSE.txt for Nexerelin's MIT license notice.
 */
package wayfarer.procgen.clusters;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.loading.IndustrySpecAPI;
import com.fs.starfarer.api.util.Misc;

import wayfarer.procgen.clusters.ClusterEntity.EntityType;

public final class ClusterIndustries {

    private ClusterIndustries() {
    }

    /** One instance of every generator, in the order and with the priorities of industryClassDefs.csv. */
    public static List<IndustryClassGen> createAll() {
        List<IndustryClassGen> list = new ArrayList<IndustryClassGen>();
        list.add(new Farming().init("farming", "Farming", 2, false));
        list.add(new Mining().init("mining", "Mining", 3, false));
        list.add(new TechMining().init("techmining", "Tech-Mining", 1, false));
        list.add(new Refining().init("refining", "Refining", 1, false));
        list.add(new LightIndustry().init("lightindustry", "Light Industry", 1, false));
        list.add(new HeavyIndustry().init("heavyindustry", "Heavy Industry", 1, false));
        list.add(new FuelProduction().init("fuelproduction", "Fuel Production", 1, false));
        list.add(new NullIndustry().init("none", "No Industry", 1, false));
        list.add(new MilitaryBase().init("militarybase", "Military Base", 0, false));
        list.add(new Commerce().init("commerce", "Commerce", 0, true));
        list.add(new Waystation().init("waystation", "Waystation", 0, true));
        list.add(new Cryosanctum().init("cryosanctum", "Cryosanctum", 0, true));
        return list;
    }

    /** Wayfarer: Nexerelin's NexUtilsMarket.getIndustryUpgradeTarget without the AotD upgrade map. */
    public static String getIndustryUpgradeTarget(String industryId) {
        IndustrySpecAPI spec = Global.getSettings().getIndustrySpec(industryId);
        if (spec == null) return null;
        return spec.getUpgrade();
    }

    /** Wayfarer: Nexerelin's NexUtilsMarket.upgradeIndustryIfCan, instant only. */
    public static boolean upgradeIndustryIfCan(Industry ind) {
        if (ind == null || !ind.canUpgrade()) return false;
        if (getIndustryUpgradeTarget(ind.getId()) == null) return false;
        ind.startUpgrading();
        ind.finishBuildingOrUpgrading();
        return true;
    }

    public abstract static class IndustryClassGen implements Comparable<IndustryClassGen> {

        protected final Set<String> industryIds;
        protected String id;
        protected String name;
        protected float priority;
        protected boolean special;
        protected Random random;
        protected ClusterMarketBuilder builder;

        public IndustryClassGen(String... industryIds) {
            this.industryIds = new LinkedHashSet<String>();
            for (String industryId : industryIds) {
                if (industryId != null) this.industryIds.add(industryId);
            }
            addDowngradesAndUpgradesToIndustryIDs();
        }

        public void addDowngradesAndUpgradesToIndustryIDs() {
            Set<String> iter = new LinkedHashSet<String>(industryIds);
            for (String base : iter) {
                addDowngradesToCollectionRecursive(base, industryIds);
            }
            for (String base : iter) {
                addUpgradesToCollectionRecursive(base, industryIds);
            }
        }

        public IndustryClassGen init(String id, String name, float priority, boolean special) {
            this.id = id;
            this.name = name;
            this.priority = priority;
            this.special = special;
            return this;
        }

        public void setBuilder(ClusterMarketBuilder builder) {
            this.builder = builder;
            this.random = builder.getRandom();
        }

        public float getPriority() {
            return priority;
        }

        public float getWeight(ClusterEntity entity) {
            return 100 * getFactionMult(entity);
        }

        protected float getFactionMult(ClusterEntity entity) {
            return ClusterFactionConfig.get(entity.market.getFactionId()).getIndustrySpawnMult(id);
        }

        public boolean canApply(ClusterEntity entity) {
            return !alreadyExistsAndAtMax(entity);
        }

        /** If false, will not appear on its own and must be specified in the faction's industry seeds. */
        public boolean canAutogen() {
            return true;
        }

        public boolean alreadyExistsAndAtMax(ClusterEntity entity) {
            for (String id : industryIds) {
                Industry ind = entity.market.getIndustry(id);
                if (ind == null) continue;
                if (getIndustryUpgradeTarget(id) == null || !ind.canUpgrade()) return true;
            }
            return false;
        }

        protected Collection<String> addDowngradesToCollectionRecursive(String industryId, Collection<String> toModify) {
            IndustrySpecAPI spec = Global.getSettings().getIndustrySpec(industryId);
            if (spec == null) return toModify;
            String downgrade = spec.getDowngrade();
            if (downgrade == null) return toModify;
            if (toModify.contains(downgrade)) return toModify;
            toModify.add(downgrade);
            addDowngradesToCollectionRecursive(downgrade, toModify);
            return toModify;
        }

        protected Collection<String> addUpgradesToCollectionRecursive(String industryId, Collection<String> toModify) {
            IndustrySpecAPI spec = Global.getSettings().getIndustrySpec(industryId);
            if (spec == null) return toModify;
            String upgrade = spec.getUpgrade();
            if (upgrade == null) return toModify;
            if (toModify.contains(upgrade)) return toModify;
            toModify.add(upgrade);
            addUpgradesToCollectionRecursive(upgrade, toModify);
            return toModify;
        }

        public float getCountWeightModifier(float divisorMult) {
            int existingCount = builder.countIndustries(this.id);
            if (existingCount == 0) return 2;

            int numMarkets = Global.getSector().getEconomy().getNumMarkets();
            float countMult = numMarkets / (float) (existingCount + 1);
            countMult /= divisorMult;
            if (countMult > 2) countMult = 2;
            return countMult;
        }

        public void apply(ClusterEntity entity) {
            String id = getIndustryIdToApply(entity);
            builder.addIndustry(entity.market, id, this.id);
            entity.numProductiveIndustries += 1;
        }

        protected String getIndustryIdToApply(ClusterEntity entity) {
            return industryIds.iterator().next();
        }

        public Set<String> getIndustryIds() {
            return industryIds;
        }

        public boolean isSpecial() {
            return special;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        @Override
        public int compareTo(IndustryClassGen o) {
            return Float.compare(priority, o.priority);
        }
    }

    public static class Farming extends IndustryClassGen {
        public static final Set<String> FARMING_CONDITIONS = new HashSet<String>(Arrays.asList(
                Conditions.FARMLAND_POOR, Conditions.FARMLAND_ADEQUATE, Conditions.FARMLAND_RICH, Conditions.FARMLAND_BOUNTIFUL
        ));

        public Farming() {
            super(Industries.FARMING, Industries.AQUACULTURE);
        }

        public boolean isWater(ClusterEntity entity) {
            return com.fs.starfarer.api.impl.campaign.econ.impl.Farming.AQUA_PLANETS.contains(entity.planetType)
                    || entity.market.hasCondition(Conditions.WATER_SURFACE);
        }

        @Override
        public float getWeight(ClusterEntity entity) {
            MarketAPI market = entity.market;
            if (entity.type != EntityType.STATION && isWater(entity))
                return 90000 * getFactionMult(entity);

            for (MarketConditionAPI cond : market.getConditions()) {
                switch (cond.getId()) {
                    case Conditions.FARMLAND_POOR:
                        return 400 * getFactionMult(entity);
                    case Conditions.FARMLAND_ADEQUATE:
                    case Conditions.FARMLAND_RICH:
                    case Conditions.FARMLAND_BOUNTIFUL:
                        return 90000 * getFactionMult(entity);
                }
            }
            return 0;
        }

        @Override
        public void apply(ClusterEntity entity) {
            MarketAPI market = entity.market;
            if (market.hasCondition(Conditions.WATER_SURFACE)) {
                for (String cond : FARMING_CONDITIONS) {
                    if (market.hasCondition(cond)) market.removeCondition(cond);
                }
                market.addCondition(Conditions.VOLTURNIAN_LOBSTER_PENS);
            }
            super.apply(entity);
        }

        @Override
        protected String getIndustryIdToApply(ClusterEntity entity) {
            return isWater(entity) ? Industries.AQUACULTURE : Industries.FARMING;
        }
    }

    public static class Mining extends IndustryClassGen {
        public Mining() {
            super(Industries.MINING);
        }

        @Override
        public float getWeight(ClusterEntity entity) {
            float weight = 0;
            MarketAPI market = entity.market;
            float factionMult = getFactionMult(entity);

            // asteroid belt/field stations always have mining
            if (entity.terrain != null) {
                if (market.hasCondition(Conditions.ORE_SPARSE) || market.hasCondition(Conditions.ORE_MODERATE))
                    return 999999 * factionMult;
            }

            for (MarketConditionAPI cond : market.getConditions()) {
                switch (cond.getId()) {
                    case Conditions.ORGANICS_TRACE:
                    case Conditions.RARE_ORE_MODERATE:
                    case Conditions.ORGANICS_COMMON:
                    case Conditions.ORE_ABUNDANT:
                    case Conditions.RARE_ORE_ABUNDANT:
                    case Conditions.ORGANICS_ABUNDANT:
                    case Conditions.ORE_RICH:
                    case Conditions.RARE_ORE_RICH:
                    case Conditions.ORGANICS_PLENTIFUL:
                    case Conditions.ORE_ULTRARICH:
                    case Conditions.RARE_ORE_ULTRARICH:
                        weight += 2000;
                        break;
                    case Conditions.VOLATILES_TRACE:
                    case Conditions.VOLATILES_DIFFUSE:
                    case Conditions.VOLATILES_ABUNDANT:
                    case Conditions.VOLATILES_PLENTIFUL:
                        return 999999 * factionMult;
                }
            }

            if (market.hasCondition(Conditions.RARE_ORE_SPARSE)
                    && (market.hasCondition(Conditions.ORE_SPARSE) || market.hasCondition(Conditions.ORE_MODERATE)))
                return 999999 * factionMult;

            return weight * factionMult;
        }
    }

    public static class TechMining extends IndustryClassGen {
        public static final Set<String> RUINS = new HashSet<String>(Arrays.asList(
                Conditions.RUINS_SCATTERED, Conditions.RUINS_WIDESPREAD, Conditions.RUINS_EXTENSIVE, Conditions.RUINS_VAST
        ));

        public TechMining() {
            super(Industries.TECHMINING);
        }

        @Override
        public boolean canApply(ClusterEntity entity) {
            if (entity.market.getFactionId().equals(Factions.LUDDIC_PATH)) return false;
            for (String ruinCond : RUINS) {
                if (entity.market.hasCondition(ruinCond)) return true;
            }
            return false;
        }

        @Override
        public float getWeight(ClusterEntity entity) {
            float mult = getFactionMult(entity);
            for (MarketConditionAPI cond : entity.market.getConditions()) {
                switch (cond.getId()) {
                    case Conditions.RUINS_SCATTERED:
                        return 200 * mult;
                    case Conditions.RUINS_WIDESPREAD:
                        return 500 * mult;
                    case Conditions.RUINS_EXTENSIVE:
                        return 1000 * mult;
                    case Conditions.RUINS_VAST:
                        return 9000 * mult;
                }
            }
            return 0;
        }
    }

    public static class Refining extends IndustryClassGen {
        public Refining() {
            super(Industries.REFINING);
        }

        @Override
        public float getWeight(ClusterEntity entity) {
            float weight = 200;
            MarketAPI market = entity.market;
            for (MarketConditionAPI cond : market.getConditions()) {
                switch (cond.getId()) {
                    case Conditions.ORE_SPARSE:
                    case Conditions.RARE_ORE_SPARSE:
                        weight += 20;
                        break;
                    case Conditions.ORE_MODERATE:
                    case Conditions.RARE_ORE_MODERATE:
                        weight += 50;
                        break;
                    case Conditions.ORE_ABUNDANT:
                    case Conditions.RARE_ORE_ABUNDANT:
                        weight += 75;
                        break;
                    case Conditions.ORE_RICH:
                    case Conditions.RARE_ORE_RICH:
                        weight += 100;
                        break;
                    case Conditions.ORE_ULTRARICH:
                    case Conditions.RARE_ORE_ULTRARICH:
                        weight += 150;
                        break;
                }
            }

            weight += (175 - market.getHazardValue()) * 2f;
            weight *= 1.5f;
            weight *= getCountWeightModifier(4);
            weight *= getFactionMult(entity);
            return weight;
        }
    }

    public static class LightIndustry extends IndustryClassGen {
        public LightIndustry() {
            super(Industries.LIGHTINDUSTRY);
        }

        @Override
        public float getWeight(ClusterEntity entity) {
            // so this isn't the default choice for little stations
            if (entity.type == EntityType.STATION && random.nextBoolean()) return -1;

            MarketAPI market = entity.market;
            float weight = 25 + market.getSize() * 4;
            for (MarketConditionAPI cond : market.getConditions()) {
                switch (cond.getId()) {
                    case Conditions.ORGANICS_TRACE:
                        weight += 20;
                        break;
                    case Conditions.ORGANICS_COMMON:
                        weight += 50;
                        break;
                    case Conditions.ORGANICS_ABUNDANT:
                        weight += 75;
                        break;
                    case Conditions.ORGANICS_PLENTIFUL:
                        weight += 100;
                        break;
                }
            }

            weight += (175 - market.getHazardValue()) * 2;
            if (HeavyIndustry.hasHeavyIndustry(market)) weight -= 100;
            if (market.hasIndustry(Industries.FUELPROD)) weight -= 75;
            if (market.isFreePort()) weight *= 2.5f;

            weight *= getFactionMult(entity);
            return weight;
        }
    }

    public static class HeavyIndustry extends IndustryClassGen {
        public static final Set<String> HEAVY_INDUSTRY = new LinkedHashSet<String>(Arrays.asList(
                Industries.HEAVYINDUSTRY, Industries.ORBITALWORKS));

        public HeavyIndustry() {
            super(Industries.HEAVYINDUSTRY, Industries.ORBITALWORKS);
        }

        @Override
        public float getWeight(ClusterEntity entity) {
            MarketAPI market = entity.market;

            // upgrades have max priority
            if (market.hasIndustry(Industries.HEAVYINDUSTRY)) return 9999 * market.getSize();

            float weight = 20 + market.getSize() * 4;
            weight += (150 - market.getHazardValue()) * 2;

            // nanoforges cause pollution on habitable worlds
            if (market.hasCondition(Conditions.POLLUTION) || !market.hasCondition(Conditions.HABITABLE))
                weight *= 2;
            else
                weight /= 2;

            if (market.hasIndustry(Industries.FUELPROD)) weight -= 200;
            if (market.hasIndustry(Industries.LIGHTINDUSTRY)) weight -= 100;

            weight *= getCountWeightModifier(9);
            weight *= getFactionMult(entity);
            return weight;
        }

        @Override
        public boolean canApply(ClusterEntity entity) {
            return !entity.market.hasIndustry(Industries.ORBITALWORKS);
        }

        @Override
        public void apply(ClusterEntity entity) {
            MarketAPI market = entity.market;
            if (market.hasIndustry(Industries.HEAVYINDUSTRY)) {
                upgradeIndustryIfCan(market.getIndustry(Industries.HEAVYINDUSTRY));
            } else {
                builder.addIndustry(market, Industries.HEAVYINDUSTRY, this.id);
            }
            entity.numProductiveIndustries += 1;
        }

        public static boolean hasHeavyIndustry(MarketAPI market) {
            for (String ind : HEAVY_INDUSTRY) {
                if (market.hasIndustry(ind)) return true;
            }
            return false;
        }
    }

    public static class FuelProduction extends IndustryClassGen {
        public FuelProduction() {
            super(Industries.FUELPROD);
        }

        @Override
        public float getWeight(ClusterEntity entity) {
            // Wayfarer: the synchrotron flavour from the faction table replaces Nexerelin's synchrotron bonus seed check
            boolean factionHasSynchrotron = ClusterFactionConfig.get(entity.market.getFactionId()).synchrotronFlavour;

            // so this isn't the default choice for little stations
            if (entity.type == EntityType.STATION && !factionHasSynchrotron && random.nextBoolean()) return -1;

            MarketAPI market = entity.market;
            float weight = market.getSize() * 8;
            for (MarketConditionAPI cond : market.getConditions()) {
                switch (cond.getId()) {
                    case Conditions.VOLATILES_TRACE:
                        weight += 5;
                        break;
                    case Conditions.VOLATILES_DIFFUSE:
                        weight += 10;
                        break;
                    case Conditions.VOLATILES_ABUNDANT:
                        weight += 15;
                        break;
                    case Conditions.VOLATILES_PLENTIFUL:
                        weight += 20;
                        break;
                }
            }

            weight += (150 - market.getHazardValue()) * 2;

            // prefer airless worlds to support a synchrotron
            if (factionHasSynchrotron && ClusterColonyItems.isSynchrotronApplicable(market))
                weight *= 9999;
            else
                weight /= 5;

            if (HeavyIndustry.hasHeavyIndustry(market)) weight -= 200;
            if (market.hasIndustry(Industries.LIGHTINDUSTRY)) weight -= 75;

            weight *= getCountWeightModifier(9);
            weight *= getFactionMult(entity);
            return weight;
        }
    }

    /** Exists so not every market gets a manufacturing industry. */
    public static class NullIndustry extends IndustryClassGen {
        public NullIndustry() {
            super((String) null);
        }

        @Override
        public float getWeight(ClusterEntity entity) {
            int size = entity.market.getSize();
            if (size >= 7) return 0;
            return (8.5f - size) * 125f;
        }

        @Override
        public void apply(ClusterEntity entity) {
            entity.numProductiveIndustries += 1;
        }

        @Override
        public boolean canApply(ClusterEntity entity) {
            return true;
        }
    }

    public static class Commerce extends IndustryClassGen {
        public Commerce() {
            super(Industries.COMMERCE);
        }

        @Override
        public float getWeight(ClusterEntity entity) {
            return Misc.getNumIndustries(entity.market) / 2f * getFactionMult(entity);
        }

        @Override
        public boolean canApply(ClusterEntity entity) {
            if (Misc.getNumIndustries(entity.market) >= Misc.getMaxIndustries(entity.market)) return false;
            return super.canApply(entity);
        }
    }

    public static class Waystation extends IndustryClassGen {
        public Waystation() {
            super(Industries.WAYSTATION);
        }

        @Override
        public float getWeight(ClusterEntity entity) {
            float weight = 2 - entity.market.getAccessibilityMod().computeEffective(0);
            if (weight < 0) weight = 0.01f;
            weight *= 1.5f;
            return weight * getFactionMult(entity);
        }
    }

    public static class Cryosanctum extends IndustryClassGen {
        public Cryosanctum() {
            super(Industries.CRYOSANCTUM);
        }

        @Override
        public float getWeight(ClusterEntity entity) {
            float weight = 6 - entity.market.getSize();
            if (weight < 0) weight = 0;
            return weight * getFactionMult(entity) / 3;
        }
    }

    /** Not generated as an economic industry; prevents crashes if a seed names it. */
    public static class MilitaryBase extends IndustryClassGen {
        public MilitaryBase() {
            super(Industries.PATROLHQ, Industries.MILITARYBASE, Industries.HIGHCOMMAND);
        }

        // Wayfarer: never applies once there's a military base, so it can't upgrade one into High Command
        @Override
        public boolean canApply(ClusterEntity entity) {
            return !entity.market.hasIndustry(Industries.MILITARYBASE) && !entity.market.hasIndustry(Industries.HIGHCOMMAND);
        }

        @Override
        public void apply(ClusterEntity entity) {
            builder.addIndustry(entity.market, Industries.MILITARYBASE, this.id);
            entity.numProductiveIndustries += 1;
        }

        @Override
        public float getWeight(ClusterEntity entity) {
            return (2 + entity.market.getSize() / 2) * 10 * getFactionMult(entity);
        }

        @Override
        public boolean canAutogen() {
            return false;
        }
    }
}
