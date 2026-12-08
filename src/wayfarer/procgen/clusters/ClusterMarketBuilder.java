/*
 * Based on exerelin.world.NexMarketBuilder, plus ExerelinProcGen.createStation and pickEntityInteractionImage, from
 * Nexerelin by Histidine (https://github.com/Histidine91/Nexerelin), used with permission. Changes for Wayfarer are
 * marked with "Wayfarer:" comments. Across the class: only instant building (no ColonyManager queue), no
 * mod-specific factions, industries or illustrations, no Nexerelin memory keys or setup data.
 * See LICENSE.txt for Nexerelin's MIT license notice.
 */
package wayfarer.procgen.clusters;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.apache.log4j.Logger;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignTerrainPlugin;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.impl.campaign.econ.FreeMarket;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.impl.campaign.ids.Planets;
import com.fs.starfarer.api.impl.campaign.ids.Submarkets;
import com.fs.starfarer.api.impl.campaign.ids.Terrain;
import com.fs.starfarer.api.impl.campaign.terrain.AsteroidBeltTerrainPlugin;
import com.fs.starfarer.api.impl.campaign.terrain.BaseRingTerrain;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.Pair;
import com.fs.starfarer.api.util.WeightedRandomPicker;

import wayfarer.procgen.clusters.ClusterEntity.EntityType;
import wayfarer.procgen.clusters.ClusterIndustries.IndustryClassGen;

/** Shared by all clusters, so industry counts, key industries and items are worked out across all of them. */
public class ClusterMarketBuilder {

    public static final float LUDDIC_MAJORITY_CHANCE = 0.15f;
    public static final float MILITARY_BASE_CHANCE = 0.5f;
    public static final float MILITARY_BASE_CHANCE_PIRATE = 0.5f;
    /**
     * Wayfarer: non-capital markets are size 4 or 5, more often 5 on habitable worlds; capitals are 6. Replaces
     * Nexerelin's size rotation arrays.
     */
    public static final float SIZE_5_CHANCE = 0.25f;
    public static final float SIZE_5_CHANCE_HABITABLE = 0.6f;
    public static final int CAPITAL_SIZE = 6;
    /** Wayfarer: 4 of vanilla's 5 faction capitals have a megaport. */
    public static final float CAPITAL_MEGAPORT_CHANCE = 0.75f;

    public static final List<String> STATION_IMAGES = Arrays.asList(
            "station_side00", "station_side02", "station_side04", "station_side06", "station_side07", "station_jangala_type");

    private static final Logger log = Global.getLogger(ClusterMarketBuilder.class);

    protected final Random random;
    protected final List<ClusterEntity> markets = new ArrayList<ClusterEntity>();
    protected final Map<String, List<ClusterEntity>> marketsByFactionId = new LinkedHashMap<String, List<ClusterEntity>>();
    protected final Map<String, Integer> currIndustryCounts = new LinkedHashMap<String, Integer>();

    protected final List<IndustryClassGen> industryClassesOrdered = new ArrayList<IndustryClassGen>();
    protected final Map<String, IndustryClassGen> industryClassesByIndustryId = new LinkedHashMap<String, IndustryClassGen>();
    protected final List<IndustryClassGen> specialIndustryClasses = new ArrayList<IndustryClassGen>();

    public ClusterMarketBuilder(Random random) {
        this.random = random;
        for (IndustryClassGen gen : ClusterIndustries.createAll()) {
            gen.setBuilder(this);
            industryClassesOrdered.add(gen);
            if (gen.isSpecial()) specialIndustryClasses.add(gen);
            for (String industryId : gen.getIndustryIds()) {
                industryClassesByIndustryId.put(industryId, gen);
            }
        }
        Collections.sort(industryClassesOrdered);
    }

    public Random getRandom() {
        return random;
    }

    public List<ClusterEntity> getMarkets() {
        return markets;
    }

    public int getMarketCount(String factionId) {
        List<ClusterEntity> list = marketsByFactionId.get(factionId);
        return list == null ? 0 : list.size();
    }

    // =========================================================================
    // sizes, counts, helpers

    protected int getWantedMarketSize(ClusterEntity data, String factionId) {
        boolean habitable = data.entity != null && data.entity.getMarket() != null
                && data.entity.getMarket().hasCondition(Conditions.HABITABLE);
        float size5Chance = habitable ? SIZE_5_CHANCE_HABITABLE : SIZE_5_CHANCE;
        int size = data.isHQ ? CAPITAL_SIZE : (random.nextFloat() < size5Chance ? 5 : 4);
        if (ClusterFactionConfig.get(factionId).pirate) size--;
        if (size < 3) size = 3;
        return size;
    }

    /**
     * Limit for productive industries, next to the game's own industry limit.
     * Wayfarer: Nexerelin's version is missing its "else"s, so every size up to 8 ends at 3.
     */
    public static int getMaxProductiveIndustries(ClusterEntity ent) {
        int size = ent.market.getSize();
        int max;
        if (size <= 4) max = 1;
        else if (size <= 6) max = 2;
        else if (size <= 8) max = 3;
        else max = 4;
        if (ent.isHQ) max += 1;
        return max;
    }

    protected float getSpecialIndustryChance(ClusterEntity ent) {
        return ent.market.getSize() * 0.08f;
    }

    public int countIndustries(String id) {
        Integer count = currIndustryCounts.get(id);
        return count == null ? 0 : count;
    }

    protected void incrementIndustryCount(String id) {
        currIndustryCounts.put(id, countIndustries(id) + 1);
    }

    public void addIndustry(MarketAPI market, String id, String idForIncrement) {
        if (alreadyHaveCanUpgrade(market, id)) {
            ClusterIndustries.upgradeIndustryIfCan(market.getIndustry(id));
            return;
        } else if (canGetViaUpgrade(market, id)) {
            String downgrade = Global.getSettings().getIndustrySpec(id).getDowngrade();
            ClusterIndustries.upgradeIndustryIfCan(market.getIndustry(downgrade));
            return;
        }

        market.addIndustry(id);
        if (idForIncrement != null) incrementIndustryCount(idForIncrement);
    }

    public static boolean canGetViaUpgrade(MarketAPI market, String industryId) {
        String downgrade = Global.getSettings().getIndustrySpec(industryId).getDowngrade();
        if (downgrade == null) return false;
        if (!market.hasIndustry(downgrade)) return false;
        return ClusterIndustries.getIndustryUpgradeTarget(downgrade) != null && market.getIndustry(downgrade).canUpgrade();
    }

    public static boolean alreadyHaveCanUpgrade(MarketAPI market, String industryId) {
        if (!market.hasIndustry(industryId)) return false;
        String upgrade = ClusterIndustries.getIndustryUpgradeTarget(industryId);
        // Wayfarer: never upgrade into High Command
        if (upgrade == null || upgrade.equals(Industries.HIGHCOMMAND)) return false;
        return market.getIndustry(industryId).canUpgrade();
    }

    public void addSpaceportOrMegaport(MarketAPI market, EntityType type, boolean isHQ) {
        // Wayfarer: capitals roll CAPITAL_MEGAPORT_CHANCE (Nexerelin's rule below gives size-6 capitals 50%)
        if (isHQ) {
            market.addIndustry(random.nextFloat() < CAPITAL_MEGAPORT_CHANCE ? Industries.MEGAPORT : Industries.SPACEPORT);
            return;
        }
        int size = market.getSize();
        if (type == EntityType.STATION) size += 1;
        if (random.nextBoolean()) size += 1;

        if (size > 6) market.addIndustry(Industries.MEGAPORT);
        else market.addIndustry(Industries.SPACEPORT);
    }

    /** The market's current orbital station and its level (1-3). */
    public static Pair<Industry, Integer> getCurrentStationAndTier(MarketAPI market) {
        Industry best = null;
        int bestLevel = 0;
        for (Industry ind : market.getIndustries()) {
            if (!ind.getSpec().hasTag(Industries.TAG_STATION)) continue;

            int level = 1;
            if (ind.getSpec().hasTag(Industries.TAG_STARFORTRESS)) level = 3;
            else if (ind.getSpec().hasTag(Industries.TAG_BATTLESTATION)) level = 2;

            if (level > bestLevel) {
                best = ind;
                bestLevel = level;
            }
        }
        if (best == null) return null;
        return new Pair<Industry, Integer>(best, bestLevel);
    }

    public void addHeavyBatteries(MarketAPI market) {
        Industry groundDef = market.getIndustry(Industries.GROUNDDEFENSES);
        if (groundDef != null) {
            ClusterIndustries.upgradeIndustryIfCan(groundDef);
            return;
        }
        addIndustry(market, Industries.HEAVYBATTERIES, null);
    }

    /**
     * Adds a station of the given size index, or upgrades the current one up to it.
     * Wayfarer: capped at ClusterFactionConfig.MAX_STATION_INDEX (tier 2, battlestation).
     */
    public void addOrUpgradeStation(MarketAPI market, int wantedSizeIndex) {
        wantedSizeIndex = Math.min(wantedSizeIndex, ClusterFactionConfig.MAX_STATION_INDEX);

        Pair<Industry, Integer> currStation = getCurrentStationAndTier(market);
        if (currStation != null) {
            boolean wantUpgrade = wantedSizeIndex + 1 > currStation.two;
            if (wantUpgrade && currStation.two < ClusterFactionConfig.MAX_STATION_INDEX + 1) {
                ClusterIndustries.upgradeIndustryIfCan(currStation.one);
            }
            return;
        }

        String station = ClusterFactionConfig.get(market.getFactionId()).getRandomDefenceStation(random, wantedSizeIndex);
        if (station != null) addIndustry(market, station, null);
    }

    /** Adds patrol/military bases, ground defenses and defense stations as appropriate to the market. */
    public void addMilitaryStructures(ClusterEntity entity) {
        MarketAPI market = entity.market;
        int marketSize = market.getSize();

        boolean isPirate = ClusterFactionConfig.get(market.getFactionId()).pirate;
        boolean isMoon = entity.type == EntityType.MOON;
        boolean isStation = entity.type == EntityType.STATION;

        int sizeForBase = 6;
        if (isMoon) sizeForBase = 5;
        else if (isStation) sizeForBase = 5;
        if (isPirate) sizeForBase -= 1;

        boolean haveBase = market.hasIndustry(Industries.MILITARYBASE) || market.hasIndustry(Industries.HIGHCOMMAND);
        boolean havePatrol = market.hasIndustry(Industries.PATROLHQ);

        boolean wantBase = !haveBase && marketSize >= sizeForBase && Misc.getNumIndustries(market) < Misc.getMaxIndustries(market);

        if (wantBase) {
            float roll = (random.nextFloat() + random.nextFloat()) * 0.5f;
            float req = isPirate ? MILITARY_BASE_CHANCE_PIRATE : MILITARY_BASE_CHANCE;
            if (roll > req) {
                if (havePatrol) ClusterIndustries.upgradeIndustryIfCan(market.getIndustry(Industries.PATROLHQ));
                else addIndustry(market, Industries.MILITARYBASE, null);
                haveBase = true;
            }
        }

        int sizeForPatrol = 5;
        if (isMoon || isStation) sizeForPatrol = 4;

        if (!haveBase && !havePatrol && marketSize >= sizeForPatrol) {
            float roll = (random.nextFloat() + random.nextFloat()) * 0.5f;
            float req = MILITARY_BASE_CHANCE;
            if (isPirate) req = MILITARY_BASE_CHANCE_PIRATE;
            // new game seeding: if we have the size for base but didn't get one, enforce patrol HQ at least
            else if (marketSize >= sizeForBase) req -= 1;
            if (roll > req) addIndustry(market, Industries.PATROLHQ, null);
        }

        if (!market.hasIndustry(Industries.HEAVYBATTERIES)) {
            int sizeForHeavyGun = 7, sizeForGun = 4;
            if (isMoon || isStation) {
                sizeForHeavyGun -= 1;
                sizeForGun -= 1;
            }
            if (haveBase) {
                sizeForHeavyGun -= 1;
                sizeForGun -= 1;
            }
            if (marketSize > sizeForHeavyGun) addHeavyBatteries(market);
            else if (marketSize > sizeForGun) addIndustry(market, Industries.GROUNDDEFENSES, null);
        }

        // capitals already have their station
        if (!entity.isHQ) {
            int size1 = 4, size2 = 6, size3 = 8;
            if (isStation) {
                size1 -= 2;
                size2 -= 2;
                size3 -= 2;
            } else if (isMoon) {
                size1 -= 1;
                size2 -= 1;
                size3 -= 1;
            }
            if (haveBase) {
                size1 -= 1;
                size2 -= 1;
                size3 -= 1;
            }

            int sizeIndex = -1;
            if (marketSize > size3) sizeIndex = 2;
            else if (marketSize > size2) sizeIndex = 1;
            else if (marketSize > size1) sizeIndex = 0;

            if (sizeIndex >= 0) addOrUpgradeStation(market, sizeIndex);
        }

        if (haveBase) entity.numProductiveIndustries += 1;
    }

    // =========================================================================
    // market creation

    public MarketAPI initMarket(ClusterEntity data, String factionId) {
        return initMarket(data, factionId, getWantedMarketSize(data, factionId));
    }

    public MarketAPI initMarket(ClusterEntity data, String factionId, int marketSize) {
        SectorEntityToken entity = data.entity;
        String planetType = data.planetType;
        boolean isStation = data.type == EntityType.STATION;
        boolean isMoon = data.type == EntityType.MOON;
        ClusterFactionConfig config = ClusterFactionConfig.get(factionId);

        MarketAPI market = entity.getMarket();
        if (market == null) {
            market = Global.getFactory().createMarket(entity.getId(), entity.getName(), marketSize);
            entity.setMarket(market);
            market.setPrimaryEntity(entity);
        } else {
            market.setSize(marketSize);
        }
        data.market = market;
        market.setFactionId(factionId);
        market.setPlanetConditionMarketOnly(false);

        market.addCondition("population_" + marketSize);
        if (market.hasCondition(Conditions.DECIVILIZED)) {
            market.removeCondition(Conditions.DECIVILIZED);
            market.addCondition(Conditions.DECIVILIZED_SUBPOP);
        }

        market.addIndustry(Industries.POPULATION);
        addSpaceportOrMegaport(market, data.type, data.isHQ);

        if (data.isHQ) {
            // Wayfarer: a military base instead of High Command (in vanilla only Sindria has one), no gamma core,
            // and a tier 2 station at most
            market.addIndustry(Industries.MILITARYBASE);
            String stationId = config.getRandomDefenceStation(random, ClusterFactionConfig.MAX_STATION_INDEX);
            if (stationId != null) market.addIndustry(stationId);

            // Wayfarer: no luddic_shrine tag on Church capitals, vanilla only uses it for the Pilgrim's Path shrines
            if (factionId.equals(Factions.DIKTAT)) market.addIndustry(Industries.LIONS_GUARD);
        }

        addMilitaryStructures(data);

        if (!isStation) {
            // Wayfarer: skips planets without an orbit (Nexerelin would throw there)
            if (planetType.equals(Planets.PLANET_TERRAN_ECCENTRIC) && !isMoon && entity.getOrbit() != null) {
                LocationAPI system = entity.getContainingLocation();
                // NexUtilsAstro.getCurrentOrbitAngle(focus, entity): the angle from the planet to its star
                float angle = Misc.getAngleInDegrees(entity.getLocation(), entity.getOrbitFocus().getLocation());
                SectorEntityToken mirror = system.addCustomEntity(entity.getId() + "_mirror", null, "stellar_mirror", factionId);
                mirror.setCircularOrbitPointingDown(entity, angle + 180, entity.getRadius() + 150, entity.getOrbit().getOrbitalPeriod());
                mirror.setCustomDescriptionId("stellar_mirror");
                SectorEntityToken shade = system.addCustomEntity(entity.getId() + "_shade", null, "stellar_shade", factionId);
                shade.setCircularOrbitPointingDown(entity, angle, entity.getRadius() + 150, entity.getOrbit().getOrbitalPeriod());
                shade.setCustomDescriptionId("stellar_shade");
                market.addCondition(Conditions.SOLAR_ARRAY);
            }
        } else {
            SectorEntityToken token = data.primary;
            if (token instanceof PlanetAPI) {
                PlanetAPI planet = (PlanetAPI) token;
                // Wayfarer: null guard for gas giants without a condition market
                if (planet.isGasGiant() && planet.getMarket() != null) {
                    MarketAPI planetMarket = planet.getMarket();
                    if (planetMarket.hasCondition(Conditions.VOLATILES_TRACE))
                        market.addCondition(Conditions.VOLATILES_TRACE);
                    if (planetMarket.hasCondition(Conditions.VOLATILES_DIFFUSE))
                        market.addCondition(Conditions.VOLATILES_ABUNDANT);
                    if (planetMarket.hasCondition(Conditions.VOLATILES_ABUNDANT))
                        market.addCondition(Conditions.VOLATILES_ABUNDANT);
                    if (planetMarket.hasCondition(Conditions.VOLATILES_PLENTIFUL))
                        market.addCondition(Conditions.VOLATILES_PLENTIFUL);
                }
            }

            if (data.terrain != null) {
                String terrainType = data.terrain.getType();
                if (terrainType.equals(Terrain.ASTEROID_BELT) || terrainType.equals(Terrain.ASTEROID_FIELD)) {
                    market.addCondition(Conditions.ORE_MODERATE);
                } else if (terrainType.equals(Terrain.RING)) {
                    // would be trace, but that produces zero volatiles at size 3
                    market.addCondition(Conditions.VOLATILES_DIFFUSE);
                }
            }
        }

        // Wayfarer: free ports set up like the economy.json loader does, so they start with the full bonus
        if (config.freePort) {
            market.setFreePort(true);
            MarketConditionAPI freeMarket = market.getCondition(Conditions.FREE_PORT);
            if (freeMarket != null && freeMarket.getPlugin() instanceof FreeMarket) {
                ((FreeMarket) freeMarket.getPlugin()).setDaysActive(100000f);
            }
        }

        // Wayfarer: the economy.json loader's tariff, instead of Nexerelin's tariff multipliers
        market.getTariff().modifyFlat("default_tariff", Global.getSector().getFaction(factionId).getTariffFraction());

        // Wayfarer: no junk or radio chatter here, the economy load adds them for every market (as for economy.json markets)
        Global.getSector().getEconomy().addMarket(market, false);
        entity.setFaction(factionId);

        pickEntityInteractionImage(entity, market, planetType, data.type);

        market.setSurveyLevel(MarketAPI.SurveyLevel.FULL);
        for (MarketConditionAPI cond : market.getConditions()) {
            cond.setSurveyed(true);
        }

        boolean luddicFaction = factionId.equals(Factions.LUDDIC_CHURCH) || factionId.equals(Factions.LUDDIC_PATH);
        if (luddicFaction || random.nextFloat() < LUDDIC_MAJORITY_CHANCE) market.addCondition(Conditions.LUDDIC_MAJORITY);

        markets.add(data);
        List<ClusterEntity> factionMarkets = marketsByFactionId.get(factionId);
        if (factionMarkets == null) {
            factionMarkets = new ArrayList<ClusterEntity>();
            marketsByFactionId.put(factionId, factionMarkets);
        }
        factionMarkets.add(data);
        // Wayfarer: track the cluster's markets
        if (data.cluster != null) data.cluster.markets.add(data);

        return market;
    }

    /** Creates a free station for the entity data prepared by the populator. */
    public SectorEntityToken createStation(ClusterEntity station, String factionId) {
        return createStation(station, factionId, getWantedMarketSize(station, factionId));
    }

    public SectorEntityToken createStation(ClusterEntity station, String factionId, int size) {
        float angle = random.nextFloat() * 360f;
        int orbitRadius = (int) station.primary.getRadius();
        PlanetAPI planet = (PlanetAPI) station.primary;
        if (planet.isMoon()) orbitRadius += 50;
        else if (planet.isGasGiant()) orbitRadius += 150;
        else if (planet.isStar()) orbitRadius += 1000;
        else orbitRadius += 100;
        float orbitDays = getOrbitalPeriod(planet, orbitRadius);

        if (station.terrain != null) {
            String terrainType = station.terrain.getType();
            CampaignTerrainPlugin plugin = station.terrain.getPlugin();
            if (terrainType.equals(Terrain.ASTEROID_BELT)) {
                // Wayfarer: clusters use vanilla belts, so MagicLib's belt plugin is not handled
                if (plugin instanceof AsteroidBeltTerrainPlugin && ((AsteroidBeltTerrainPlugin) plugin).params != null) {
                    AsteroidBeltTerrainPlugin abt = (AsteroidBeltTerrainPlugin) plugin;
                    orbitRadius = (int) abt.params.middleRadius;
                    orbitDays = (abt.params.minOrbitDays + abt.params.maxOrbitDays) / 2;
                }
            } else if (terrainType.equals(Terrain.RING)) {
                BaseRingTerrain brt = (BaseRingTerrain) plugin;
                orbitRadius = (int) brt.params.middleRadius;
                orbitDays = getOrbitalPeriod(planet, orbitRadius);
            } else if (terrainType.equals(Terrain.ASTEROID_FIELD)) {
                orbitRadius = (int) Misc.getDistance(station.primary, station.terrain);
                orbitDays = station.terrain.getCircularOrbitPeriod();
                angle = Misc.getAngleInDegrees(station.primary.getLocation(), station.terrain.getLocation());
            }
        }

        // Wayfarer: generated ids, so a station can't collide with an existing entity or market id
        String id = "wayfarer_cluster_station_" + Misc.genUID();

        String stationImage = STATION_IMAGES.get(random.nextInt(STATION_IMAGES.size()));

        SectorEntityToken newStation = station.starSystem.addCustomEntity(id, station.name, stationImage, factionId);
        newStation.setCircularOrbitPointingDown(planet, angle, orbitRadius, orbitDays);
        newStation.setCustomDescriptionId("orbital_station_default");
        station.entity = newStation;

        initMarket(station, factionId, size);
        return newStation;
    }

    /** Nexerelin's NexUtilsAstro.getOrbitalPeriod. */
    public static float getOrbitalPeriod(SectorEntityToken primary, float orbitRadius) {
        float density = getDensity(primary);
        if (density == 0) return 99999999;
        float primaryRadius = primary.getRadius() * 0.01f;
        orbitRadius *= 1 / 62.5f;

        float mass = (float) Math.floor(4f / 3f * Math.PI * Math.pow(primaryRadius, 3));
        mass *= density;
        float radiusCubed = (float) Math.pow(orbitRadius, 3);
        return (float) (2 * Math.PI * Math.sqrt(radiusCubed / mass) * 2);
    }

    /** Nexerelin's NexUtilsAstro.getDensity. */
    public static float getDensity(SectorEntityToken primary) {
        if (primary instanceof PlanetAPI) {
            PlanetAPI planet = (PlanetAPI) primary;
            if (planet.getSpec().isNebulaCenter()) return 0;
            if (planet.getSpec().isBlackHole()) return 16;
            if (planet.getTypeId().equals("star_dark") || planet.getSpec().isPulsar()) return 8;
            else if (planet.isStar()) return 0.5f;
            else if (planet.isGasGiant()) return 0.5f;
        }
        return 2;
    }

    // =========================================================================
    // industries

    /** Adds the faction's key industries (industry seeds) to its most suitable cluster markets. */
    public void addKeyIndustriesForFaction(String factionId) {
        List<ClusterEntity> entities = marketsByFactionId.get(factionId);
        if (entities == null) return;

        ClusterFactionConfig conf = ClusterFactionConfig.get(factionId);
        // Wayfarer: seeds only have a multiplier (no vanilla faction config uses Nexerelin's fixed seed count), and a
        // seed without a generator throws instead of being skipped
        for (ClusterFactionConfig.IndustrySeed seed : conf.industrySeeds) {
            int count = 0;
            if (seed.mult > 0) {
                float fromMult = seed.mult * entities.size();
                count += (int) (seed.roundUp ? Math.ceil(fromMult) : Math.floor(fromMult));
            }
            if (count == 0) continue;

            IndustryClassGen gen = industryClassesByIndustryId.get(seed.industryId);
            if (gen == null) throw new RuntimeException("Wayfarer: no industry generator for seed " + seed.industryId);

            List<Pair<ClusterEntity, Float>> ordered = new ArrayList<Pair<ClusterEntity, Float>>();
            for (ClusterEntity entity : entities) {
                if (entity.market.getIndustries().size() >= 12) continue;
                if (Misc.getNumIndustries(entity.market) >= Misc.getMaxIndustries(entity.market)) continue;

                if (entity.market.hasIndustry(seed.industryId)) {
                    count -= 1;
                    continue;
                }
                if (!gen.canApply(entity)) continue;

                ordered.add(new Pair<ClusterEntity, Float>(entity, gen.getWeight(entity)));
            }

            Collections.sort(ordered, new Comparator<Pair<ClusterEntity, Float>>() {
                public int compare(Pair<ClusterEntity, Float> p1, Pair<ClusterEntity, Float> p2) {
                    return p1.two.compareTo(p2.two);
                }
            });

            for (int i = 0; i < count; i++) {
                if (ordered.isEmpty()) break;
                Pair<ClusterEntity, Float> highest = ordered.remove(ordered.size() - 1);
                MarketAPI market = highest.one.market;
                log.info("Wayfarer: adding key industry " + seed.industryId + " to " + highest.one.name);
                addIndustry(market, seed.industryId, gen.getId());
                if (seed.industryId.equals(Industries.ORBITALWORKS)) {
                    market.removeIndustry(Industries.HEAVYINDUSTRY, null, false);
                    highest.one.numProductiveIndustries -= 1;
                }
                highest.one.numProductiveIndustries += 1;
            }
        }
    }

    /**
     * Removes generators in reverse order from {@code from} and adds them to {@code picker} with their weight, until
     * {@code from} is empty or the next priority tier is reached.
     */
    protected void loadPicker(ClusterEntity ent, WeightedRandomPicker<IndustryClassGen> picker, List<IndustryClassGen> from) {
        Float currPriority = null;
        while (!from.isEmpty()) {
            int nextIndex = from.size() - 1;
            float priority = from.get(nextIndex).getPriority();
            if (currPriority == null) currPriority = priority;
            else if (priority < currPriority) break;

            IndustryClassGen next = from.remove(nextIndex);
            float weight = next.getWeight(ent);
            if (weight <= 0) continue;
            picker.add(next, weight);
        }
    }

    /** Fills the market with productive industries, up to the number permitted for its size. */
    public void addIndustriesToMarket(ClusterEntity entity, float minPriority, float maxPriority) {
        int max = getMaxProductiveIndustries(entity);
        if (entity.numProductiveIndustries >= max) return;

        List<IndustryClassGen> availableIndustries = new ArrayList<IndustryClassGen>();
        for (IndustryClassGen gen : industryClassesOrdered) {
            if (gen.isSpecial()) continue;
            if (!gen.canAutogen()) continue;
            if (!gen.canApply(entity)) continue;
            if (gen.getPriority() < minPriority) continue;
            if (gen.getPriority() > maxPriority) continue;
            availableIndustries.add(gen);
        }

        WeightedRandomPicker<IndustryClassGen> picker = new WeightedRandomPicker<IndustryClassGen>(random);
        int tries = 0;
        while (Misc.getNumIndustries(entity.market) < Misc.getMaxIndustries(entity.market)
                && entity.numProductiveIndustries < max) {
            tries++;
            if (tries > 50) break;
            if (entity.market.getIndustries().size() >= 12) break;
            if (availableIndustries.isEmpty()) break;

            if (picker.isEmpty()) loadPicker(entity, picker, availableIndustries);

            IndustryClassGen gen = picker.pickAndRemove();
            if (gen == null) continue;
            gen.apply(entity);
        }
    }

    public void addSpecialIndustries(ClusterEntity entity) {
        if (entity.market.getIndustries().size() >= 12) return;
        if (random.nextFloat() > getSpecialIndustryChance(entity)) return;

        WeightedRandomPicker<IndustryClassGen> specialPicker = new WeightedRandomPicker<IndustryClassGen>(random);
        for (IndustryClassGen gen : specialIndustryClasses) {
            if (!gen.canAutogen()) continue;
            if (!gen.canApply(entity)) continue;
            float weight = gen.getWeight(entity);
            if (weight <= 0) continue;
            specialPicker.add(gen, weight);
        }
        IndustryClassGen picked = specialPicker.pick();
        if (picked != null) picked.apply(entity);
    }

    // Farms and mines (priority 2 and 3) go first, so other industries don't use up the industry limit before them.
    public void addPrimaryIndustriesToMarkets() {
        List<ClusterEntity> marketsCopy = new ArrayList<ClusterEntity>(markets);
        Collections.shuffle(marketsCopy, random);
        for (ClusterEntity ent : marketsCopy) {
            addIndustriesToMarket(ent, 2, Integer.MAX_VALUE);
        }
    }

    public void addFurtherIndustriesToMarkets() {
        List<ClusterEntity> marketsCopy = new ArrayList<ClusterEntity>(markets);
        Collections.shuffle(marketsCopy, random);
        for (ClusterEntity ent : marketsCopy) {
            addIndustriesToMarket(ent, Integer.MIN_VALUE, 2);
            addSpecialIndustries(ent);
        }
    }

    /** Wayfarer: the economy.json loader's default submarkets, added once every industry is in. */
    public void addSubmarkets() {
        for (ClusterEntity ent : markets) {
            MarketAPI market = ent.market;
            market.addSubmarket(Submarkets.SUBMARKET_OPEN);
            market.addSubmarket(Submarkets.SUBMARKET_BLACK);
            market.addSubmarket(Submarkets.SUBMARKET_STORAGE);
            if (market.hasIndustry(Industries.MILITARYBASE) || market.hasIndustry(Industries.HIGHCOMMAND)) {
                market.addSubmarket(Submarkets.GENERIC_MILITARY);
            }
        }
    }

    // =========================================================================
    // interaction images

    protected void pickEntityInteractionImage(SectorEntityToken entity, MarketAPI market, String planetType, EntityType entityType) {
        WeightedRandomPicker<String[]> allowedImages = new WeightedRandomPicker<String[]>(random);
        allowedImages.add(new String[]{"illustrations", "cargo_loading"});
        allowedImages.add(new String[]{"illustrations", "hound_hangar"});
        allowedImages.add(new String[]{"illustrations", "space_bar"});

        String factionId = market.getFactionId();
        boolean isStation = entityType == EntityType.STATION;
        boolean isMoon = entityType == EntityType.MOON;
        int size = market.getSize();
        boolean largeMarket = size >= 5;
        if (isStation) largeMarket = size >= 4;

        if (market.hasCondition(Conditions.URBANIZED_POLITY) || largeMarket) {
            if (!factionId.equals(Factions.LUDDIC_PATH)) {
                allowedImages.add(new String[]{"illustrations", "urban00"});
                allowedImages.add(new String[]{"illustrations", "urban01"});
                allowedImages.add(new String[]{"illustrations", "urban02"});
                allowedImages.add(new String[]{"illustrations", "urban03"});
                // Wayfarer: no "corporate_lobby", Nexerelin ships that illustration itself
            }
            if (!isStation && planetType.contains(Planets.TUNDRA)) {
                allowedImages.add(new String[]{"illustrations", "eochu_bres"});
            }
        }
        if (!isStation && market.hasIndustry(Industries.MINING)) {
            allowedImages.add(new String[]{"illustrations", "mine"});
        }
        if (largeMarket) {
            allowedImages.add(new String[]{"illustrations", "industrial_megafacility"});
            allowedImages.add(new String[]{"illustrations", "city_from_above"});
        }
        if (isStation && largeMarket) {
            allowedImages.add(new String[]{"illustrations", "jangala_station"});
            allowedImages.add(new String[]{"illustrations", "orbital"});
        }
        if (factionId.equals(Factions.PIRATES)) {
            allowedImages.add(new String[]{"illustrations", "pirate_station"});
        }
        if (!isStation && (planetType.equals("rocky_metallic") || planetType.equals("rocky_barren") || planetType.equals("barren-bombarded"))) {
            allowedImages.add(new String[]{"illustrations", "vacuum_colony"});
        }
        if (factionId.equals(Factions.LUDDIC_CHURCH)) {
            allowedImages.add(new String[]{"illustrations", "luddic_shrine"});
            if (planetType.contains(Planets.PLANET_TERRAN)) allowedImages.add(new String[]{"illustrations", "gilead"});
        }

        if (planetType.contains(Planets.DESERT) && isMoon)
            allowedImages.add(new String[]{"illustrations", "desert_moons_ruins"});
        if (planetType.equals(Planets.PLANET_TERRAN_ECCENTRIC))
            allowedImages.add(new String[]{"illustrations", "eventide"});
        if (planetType.equals(Planets.PLANET_WATER))
            allowedImages.add(new String[]{"illustrations", "volturn"});
        if (planetType.contains(Planets.ARID))
            allowedImages.add(new String[]{"illustrations", "mazalot"});
        if (planetType.contains(Planets.BARREN))
            allowedImages.add(new String[]{"illustrations", "kazeron"});
        if (planetType.contains("cryovolcanic") || planetType.contains("frozen"))
            allowedImages.add(new String[]{"illustrations", "ilm"});

        String[] illustration = allowedImages.pick();
        entity.setInteractionImage(illustration[0], illustration[1]);
    }
}
