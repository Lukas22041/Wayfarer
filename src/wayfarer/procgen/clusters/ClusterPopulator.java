/*
 * Based on exerelin.world.ExerelinProcGen from Nexerelin by Histidine (https://github.com/Histidine91/Nexerelin),
 * used with permission. Changes for Wayfarer are marked with "Wayfarer:" comments. Across the class: one instance
 * per cluster, working only on that cluster's systems and factions; no player homeworld, free start, Antioch, Avesta,
 * mod faction specials or Cabal; ordered collections throughout, so a seed always gives the same clusters.
 * See LICENSE.txt for Nexerelin's MIT license notice.
 */
package wayfarer.procgen.clusters;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.apache.log4j.Logger;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignTerrainAPI;
import com.fs.starfarer.api.campaign.JumpPointAPI;
import com.fs.starfarer.api.campaign.JumpPointAPI.JumpDestination;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.NascentGravityWellAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Planets;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.ids.Terrain;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithTriggers;
import com.fs.starfarer.api.impl.campaign.procgen.NameAssigner;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator.StarSystemType;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

import wayfarer.procgen.clusters.ClusterEntity.EntityType;

public class ClusterPopulator {

    /** This proportion of systems is seeded with at least one pirate market. */
    public static final float FORCE_PIRATES_IN_SYSTEM_CHANCE = 0.3f;
    public static final float NEARBY_ENTITY_CHECK_DIST_SQ = 500 * 500;
    public static final Set<String> ALLOWED_STATION_TERRAIN = new LinkedHashSet<String>(Arrays.asList(
            Terrain.ASTEROID_BELT, Terrain.ASTEROID_FIELD, Terrain.RING));
    public static final Set<String> DEFAULT_TERRAIN_NAMES = new LinkedHashSet<String>(Arrays.asList(
            "Asteroid Belt", "Asteroid Field", "Ring System"));
    public static final List<String> STATION_NAMES = Arrays.asList(
            "Base", "Orbital", "Trading Post", "HQ", "Post", "Dock", "Mantle", "Ledge", "Customs", "Nest", "Station",
            "Port", "Quey", "Terminal", "Exchange", "View", "Wall", "Habitat", "Shipyard", "Backwater", "Command");

    // Wayfarer: per-cluster limits, replacing Nexerelin's setup data
    public static final int MIN_PLANETS = 8;
    public static final int MAX_PLANETS = 11;
    public static final int MAX_PLANETS_PER_SYSTEM = 3;
    public static final int MIN_STATIONS = 2;
    public static final int MAX_STATIONS = 3;
    public static final int MAX_MARKETS_PER_SYSTEM = 4;
    /**
     * Wayfarer: markets every HQ faction gets in its cluster at least, the capital included. The capital's system gets
     * one more, the rest go to other systems of the cluster.
     */
    public static final int MIN_HQ_FACTION_MARKETS = 3;
    /** Wayfarer: the first capital is picked from this many of the best candidates. */
    public static final int FIRST_HQ_TOP_CANDIDATES = 3;
    /** Wayfarer: capital weight multipliers for moons and for bodies below SMALL_BODY_RADIUS. */
    public static final float HQ_MOON_MULT = 0.5f;
    public static final float HQ_SMALL_BODY_MULT = 0.3f;
    public static final float SMALL_BODY_RADIUS = 90f;
    /** Wayfarer: planet types that never get a market, as none of these are inhabited in the core worlds. */
    public static final Set<String> BLACKLISTED_PLANET_TYPES = new LinkedHashSet<String>(Arrays.asList(
            Planets.PLANET_LAVA, Planets.PLANET_LAVA_MINOR));

    private static final Logger log = Global.getLogger(ClusterPopulator.class);

    protected final ClusterData cluster;
    protected final ClusterMarketBuilder marketSetup;
    protected final ClusterThemeHelper themeHelper;
    protected final Set<String> alreadyUsedStationNames;
    protected final Random random;

    protected final int numPlanets;
    protected final int numStations;

    protected final Set<StarSystemAPI> systemsWithGates = new LinkedHashSet<StarSystemAPI>();
    protected final Set<StarSystemAPI> populatedSystems = new LinkedHashSet<StarSystemAPI>();
    protected final Map<StarSystemAPI, Float> positiveDesirabilityBySystem = new LinkedHashMap<StarSystemAPI, Float>();
    protected final Map<StarSystemAPI, List<ClusterEntity>> marketsBySystem = new LinkedHashMap<StarSystemAPI, List<ClusterEntity>>();
    protected final Map<StarSystemAPI, ClusterEntity> capitalsBySystem = new LinkedHashMap<StarSystemAPI, ClusterEntity>();
    protected final List<ClusterEntity> planets = new ArrayList<ClusterEntity>();
    protected final Set<ClusterEntity> habitablePlanets = new LinkedHashSet<ClusterEntity>();
    protected final Set<ClusterEntity> desirablePlanets = new LinkedHashSet<ClusterEntity>();
    protected final Set<ClusterEntity> populatedPlanets = new LinkedHashSet<ClusterEntity>();
    protected final List<ClusterEntity> stations = new ArrayList<ClusterEntity>();
    protected final Map<SectorEntityToken, ClusterEntity> procGenEntitiesByToken = new LinkedHashMap<SectorEntityToken, ClusterEntity>();
    protected final Map<PlanetAPI, Float> planetDesirabilityCache = new LinkedHashMap<PlanetAPI, Float>();

    public ClusterPopulator(ClusterData cluster, ClusterMarketBuilder marketSetup, ClusterThemeHelper themeHelper,
                            Set<String> alreadyUsedStationNames) {
        this.cluster = cluster;
        this.marketSetup = marketSetup;
        this.themeHelper = themeHelper;
        this.alreadyUsedStationNames = alreadyUsedStationNames;
        this.random = marketSetup.getRandom();
        this.numPlanets = MIN_PLANETS + random.nextInt(MAX_PLANETS - MIN_PLANETS + 1);
        this.numStations = MIN_STATIONS + random.nextInt(MAX_STATIONS - MIN_STATIONS + 1);
    }

    /**
     * @param forcePirates Wayfarer: adds one pirate market if the normal rolls placed none (ClusterGenerator sets it
     *                     when the clusters would otherwise end up with too few pirates).
     */
    public void populate(boolean forcePirates) {
        for (StarSystemAPI system : cluster.systems) {
            // Wayfarer: Nexerelin's getCoreSystems skipped these; pulsars are rerolled already, this is a safety net
            if (system.hasPulsar()) continue;
            positiveDesirabilityBySystem.put(system, 0f);
            marketsBySystem.put(system, new ArrayList<ClusterEntity>());
            // Wayfarer: Nexerelin filled this in getCoreSystems
            if (!system.getEntitiesWithTag(Tags.GATE).isEmpty()) systemsWithGates.add(system);
        }
        for (StarSystemAPI system : marketsBySystem.keySet()) {
            createEntityDataForSystem(system);
        }

        pickPopulatedPlanets();
        renameSystems();
        prepFreeStations();
        populateSector(forcePirates);
        setCapitals();
        for (StarSystemAPI system : populatedSystems) {
            ClusterEntity capital = capitalsBySystem.get(system);
            if (capital == null) continue;
            themeHelper.activateObjectives(system, capital.market.getFactionId());
            moveJumpPointToCapital(system, capital);
        }
    }

    // =========================================================================
    // Wayfarer: jump point next to the main world

    public static final float JUMP_POINT_CLEARANCE = 500f;

    /**
     * Like most core systems, puts the inner jump point on an L4/L5 point of the system's main world (or of the planet
     * it orbits) and names it after the world or the system; a jump point already on that orbit is only renamed.
     * Vanilla procgen picks a random inner L-point before any market exists. The hyperspace side is generated again afterwards, as the core scripts do after placing theirs.
     */
    protected void moveJumpPointToCapital(StarSystemAPI system, ClusterEntity capital) {
        if (system.getType() == StarSystemType.NEBULA) return;

        SectorEntityToken anchor = capital.type == EntityType.PLANET ? capital.entity : capital.primary;
        if (!(anchor instanceof PlanetAPI) || ((PlanetAPI) anchor).isStar() || ((PlanetAPI) anchor).isMoon()) return;
        SectorEntityToken focus = anchor.getOrbitFocus();
        if (focus == null || anchor.getCircularOrbitRadius() <= 0) return;

        float orbitRadius = anchor.getCircularOrbitRadius();
        float orbitDays = anchor.getCircularOrbitPeriod();

        // vanilla's inner or outer jump point may already sit on the world's orbit; then it only gets the name
        for (SectorEntityToken point : system.getJumpPoints()) {
            if (point.getOrbitFocus() == focus && Math.abs(point.getCircularOrbitRadius() - orbitRadius) < 1f) {
                nameJumpPointAfterCapital(system, capital, anchor, (JumpPointAPI) point);
                return;
            }
        }

        JumpPointAPI inner = null;
        for (SectorEntityToken point : system.getJumpPoints()) {
            if ("Inner System Jump-point".equals(point.getName())) inner = (JumpPointAPI) point;
        }

        float anchorAngle = Misc.getAngleInDegrees(focus.getLocation(), anchor.getLocation());
        List<Float> angles = new ArrayList<Float>();
        for (float offset : new float[]{-StarSystemGenerator.LAGRANGE_OFFSET, StarSystemGenerator.LAGRANGE_OFFSET}) {
            float angle = anchorAngle + offset;
            Vector2f location = Misc.getUnitVectorAtDegreeAngle(angle);
            location.scale(orbitRadius);
            Vector2f.add(location, focus.getLocation(), location);
            if (isClearForJumpPoint(system, location, inner)) angles.add(angle);
        }
        if (angles.isEmpty()) return;
        float angle = angles.get(random.nextInt(angles.size()));

        if (inner == null) {
            inner = Global.getFactory().createJumpPoint(null, "");
            inner.setStandardWormholeToHyperspaceVisual();
            system.addEntity(inner);
        }
        inner.setCircularOrbit(focus, angle, orbitRadius, orbitDays);
        nameJumpPointAfterCapital(system, capital, anchor, inner);
    }

    protected void nameJumpPointAfterCapital(StarSystemAPI system, ClusterEntity capital, SectorEntityToken anchor, JumpPointAPI point) {
        point.setRelatedPlanet(((PlanetAPI) anchor).isGasGiant() ? null : anchor);
        boolean nameAfterWorld = capital.type != EntityType.STATION && random.nextBoolean();
        point.setName((nameAfterWorld ? capital.entity.getName() : system.getBaseName()) + " Jump-point");
        regenerateHyperspaceJumpPoints(system);
    }

    protected boolean isClearForJumpPoint(StarSystemAPI system, Vector2f location, JumpPointAPI ignore) {
        for (PlanetAPI planet : system.getPlanets()) {
            if (Misc.getDistance(planet.getLocation(), location) < JUMP_POINT_CLEARANCE) return false;
        }
        for (SectorEntityToken point : system.getJumpPoints()) {
            if (point != ignore && Misc.getDistance(point.getLocation(), location) < JUMP_POINT_CLEARANCE) return false;
        }
        return true;
    }

    /** Removes the system's autogenerated hyperspace entities and generates them again from the current jump points. */
    protected void regenerateHyperspaceJumpPoints(StarSystemAPI system) {
        LocationAPI hyperspace = Global.getSector().getHyperspace();
        for (JumpPointAPI point : new ArrayList<JumpPointAPI>(system.getAutogeneratedJumpPointsInHyper())) {
            hyperspace.removeEntity(point);
        }
        for (NascentGravityWellAPI well : new ArrayList<NascentGravityWellAPI>(system.getAutogeneratedNascentWellsInHyper())) {
            hyperspace.removeEntity(well);
        }
        for (SectorEntityToken token : system.getJumpPoints()) {
            JumpPointAPI point = (JumpPointAPI) token;
            for (JumpDestination dest : new ArrayList<JumpDestination>(point.getDestinations())) {
                if (dest.getDestination() != null && dest.getDestination().getContainingLocation() == hyperspace) {
                    point.removeDestination(dest.getDestination());
                }
            }
        }
        // the same arguments as StarSystemGenerator.generateSystem
        system.autogenerateHyperspaceJumpPoints(true, false);
        new NameAssigner(null).updateJumpPointDestinationNames(system);
    }

    // =========================================================================
    // planet scoring and picking

    protected void addDesirabilityForSystem(StarSystemAPI system, float amount) {
        Float current = positiveDesirabilityBySystem.get(system);
        if (current != null) amount += current;
        positiveDesirabilityBySystem.put(system, amount);
    }

    protected float getDesirabilityForMarketCondition(MarketConditionAPI cond) {
        switch (cond.getId()) {
            case Conditions.HABITABLE:
                return 2;
            case Conditions.MILD_CLIMATE:
                return 0.5f;
            case Conditions.ORE_MODERATE:
            case Conditions.RARE_ORE_MODERATE:
            case Conditions.ORGANICS_COMMON:
                return 0.15f;
            case Conditions.ORE_ABUNDANT:
            case Conditions.RARE_ORE_ABUNDANT:
            case Conditions.ORGANICS_ABUNDANT:
            case Conditions.VOLATILES_TRACE:
                return 0.3f;
            case Conditions.ORE_RICH:
            case Conditions.RARE_ORE_RICH:
            case Conditions.ORGANICS_PLENTIFUL:
            case Conditions.VOLATILES_DIFFUSE:
                return 0.6f;
            case Conditions.ORE_ULTRARICH:
            case Conditions.RARE_ORE_ULTRARICH:
            case Conditions.VOLATILES_ABUNDANT:
                return 1f;
            case Conditions.VOLATILES_PLENTIFUL:
                return 1.5f;
            case Conditions.FARMLAND_ADEQUATE:
            case Conditions.WATER_SURFACE:
                return 0.2f;
            case Conditions.FARMLAND_RICH:
                return 0.35f;
            case Conditions.FARMLAND_BOUNTIFUL:
                return 0.6f;
            case Conditions.NO_ATMOSPHERE:
                return 0;
            case Conditions.HIGH_GRAVITY:
                return -0.5f;
        }
        if (cond.getGenSpec() != null) {
            float hazard = cond.getGenSpec().getHazard();
            if (hazard >= 0.5f) return -0.3f;
            else if (hazard >= 0.25f) return -0.15f;
        }
        return 0;
    }

    protected float getDesirability(PlanetAPI planet) {
        Float cached = planetDesirabilityCache.get(planet);
        if (cached != null) return cached;

        MarketAPI market = planet.getMarket();
        if (market == null) return 0;

        float desirability = 0.5f;
        for (MarketConditionAPI cond : market.getConditions()) {
            desirability += getDesirabilityForMarketCondition(cond);
        }

        if (isInCorona(planet)) desirability -= 1;
        if (systemsWithGates.contains(planet.getStarSystem())) desirability += 1;

        planetDesirabilityCache.put(planet, desirability);
        return desirability;
    }

    protected boolean isInCorona(PlanetAPI planet) {
        StarSystemAPI system = planet.getStarSystem();
        if (system == null) return false;
        return HubMissionWithTriggers.isNearCorona(system, planet.getLocation());
    }

    protected void createEntityDataForSystem(StarSystemAPI system) {
        for (PlanetAPI planet : system.getPlanets()) {
            if (planet.isStar()) continue;
            if (planet.getMarket() == null || !planet.getMarket().isPlanetConditionMarketOnly()) continue;
            if (planet.hasTag(Tags.NOT_RANDOM_MISSION_TARGET)) continue;
            if (BLACKLISTED_PLANET_TYPES.contains(planet.getTypeId())) continue; // Wayfarer

            if (planet.isGasGiant()) {
                // gas giants are of interest even though we won't populate them directly
                addDesirabilityForSystem(system, getDesirability(planet));
                continue;
            }

            ClusterEntity planetData = ClusterEntity.create(planet, cluster);
            planetData.desirability = getDesirability(planet);
            procGenEntitiesByToken.put(planet, planetData);
            planets.add(planetData);
            if (planetData.desirability >= 0) {
                desirablePlanets.add(planetData);
                addDesirabilityForSystem(system, planetData.desirability);
            }
            if (planet.getMarket().hasCondition(Conditions.HABITABLE)) {
                habitablePlanets.add(planetData);
            }
        }
    }

    protected List<ClusterEntity> getPopulatedMoons(ClusterEntity planet) {
        List<ClusterEntity> results = new ArrayList<ClusterEntity>();
        for (ClusterEntity maybeMoon : populatedPlanets) {
            if (maybeMoon.type != EntityType.MOON) continue;
            if (maybeMoon.primary == planet.entity) results.add(maybeMoon);
        }
        return results;
    }

    protected void removePopulatedPlanet(ClusterEntity toRemove) {
        populatedPlanets.remove(toRemove);
        StarSystemAPI system = toRemove.starSystem;
        // Wayfarer: Nexerelin adds the entity to the system's list again here instead of removing it
        marketsBySystem.get(system).remove(toRemove);
        if (marketsBySystem.get(system).isEmpty()) populatedSystems.remove(system);
    }

    /**
     * Fills the populated planets with planets from the given candidates, skipping systems that already have too many.
     */
    protected void pickPopulatedPlanets(WeightedRandomPicker<ClusterEntity> picker, Collection<ClusterEntity> candidates) {
        picker.clear();
        for (ClusterEntity planet : candidates) {
            if (populatedPlanets.contains(planet)) continue;

            float weight = Math.max(planet.desirability + 1, 0.2f);
            if (populatedSystems.contains(planet.starSystem)) weight *= 99; // strongly prefer already inhabited systems
            picker.add(planet, weight);
        }

        while (populatedPlanets.size() < numPlanets && !picker.isEmpty()) {
            ClusterEntity candidate = picker.pickAndRemove();
            int numMarketsInSystem = marketsBySystem.get(candidate.starSystem).size();
            if (numMarketsInSystem >= MAX_PLANETS_PER_SYSTEM) continue;

            // don't populate a moon if its primary is already populated and nicer; if we're nicer, remove that instead
            if (candidate.type == EntityType.MOON) {
                ClusterEntity primary = procGenEntitiesByToken.get(candidate.primary);
                // Wayfarer: only compares with the primary if it's actually populated (Nexerelin compared with any
                // primary that has entity data, skipping moons of better but unpopulated planets)
                if (primary != null && populatedPlanets.contains(primary)) {
                    if (primary.desirability >= candidate.desirability) continue;
                    else removePopulatedPlanet(primary);
                }
            } else {
                // don't populate a planet if any of its moons are nicer
                List<ClusterEntity> populatedMoons = getPopulatedMoons(candidate);
                boolean shouldSkip = false;
                for (ClusterEntity moon : populatedMoons) {
                    if (moon.desirability > candidate.desirability) {
                        shouldSkip = true;
                        break;
                    }
                }
                if (shouldSkip) continue;
                for (ClusterEntity moon : populatedMoons) removePopulatedPlanet(moon);
            }

            populatedPlanets.add(candidate);
            populatedSystems.add(candidate.starSystem);
            marketsBySystem.get(candidate.starSystem).add(candidate);
        }
    }

    /** Picks habitable planets first, then non-habitable but otherwise desirable planets, then the rest. */
    protected void pickPopulatedPlanets() {
        WeightedRandomPicker<ClusterEntity> picker = new WeightedRandomPicker<ClusterEntity>(random);
        List<ClusterEntity> desirableNotHabitable = new ArrayList<ClusterEntity>(desirablePlanets);
        desirableNotHabitable.removeAll(habitablePlanets);
        List<ClusterEntity> notDesirable = new ArrayList<ClusterEntity>();
        for (ClusterEntity entity : planets) {
            if (!desirablePlanets.contains(entity)) notDesirable.add(entity);
        }

        List<ClusterEntity> habitablePlanetsList = new ArrayList<ClusterEntity>(habitablePlanets);
        Collections.sort(habitablePlanetsList, DESIRABILITY_COMPARATOR);
        pickPopulatedPlanets(picker, habitablePlanetsList);

        Collections.sort(desirableNotHabitable, DESIRABILITY_COMPARATOR);
        pickPopulatedPlanets(picker, desirableNotHabitable);

        Collections.sort(notDesirable, DESIRABILITY_COMPARATOR);
        pickPopulatedPlanets(picker, notDesirable);
    }

    protected void renameSystems() {
        for (StarSystemAPI system : populatedSystems) {
            if (!NameAssigner.isNameSpecial(system)) NameAssigner.assignSpecialNames(system);
            for (SectorEntityToken entity : system.getPlanets()) {
                if (entity.getMarket() != null) entity.getMarket().setName(entity.getName());
            }
        }
    }

    // =========================================================================
    // stations

    protected boolean isStationNameAlreadyUsed(String newName) {
        return alreadyUsedStationNames.contains(newName);
    }

    public String getStationName(SectorEntityToken target, CampaignTerrainAPI terrain) {
        WeightedRandomPicker<String> picker = new WeightedRandomPicker<String>(random);
        picker.addAll(STATION_NAMES);
        String name = target.getName();

        // try to name the station after the terrain it's in
        if (terrain != null && terrain.getName() != null && !terrain.getName().isEmpty()
                && !DEFAULT_TERRAIN_NAMES.contains(terrain.getName())) {
            String[] terrainNames = terrain.getName().split(" ");
            boolean isL4OrL5 = terrainNames.length >= 2
                    && (terrainNames[1].equalsIgnoreCase("L4") || terrainNames[1].equalsIgnoreCase("L5"));

            if (isL4OrL5) {
                name = terrainNames[0] + " " + terrainNames[1];
            } else {
                for (String terrainName : terrainNames) {
                    if (terrainName.isEmpty()) continue;
                    if (terrainName.equalsIgnoreCase("The")) continue;
                    name = terrainName;
                    break;
                }
            }
        }

        String ret;
        do {
            ret = name + " " + picker.pickAndRemove();
        } while (isStationNameAlreadyUsed(ret) && !picker.isEmpty());
        return ret;
    }

    /** @param target the entity to orbit if it's not terrain; can also be the terrain */
    protected ClusterEntity createEntityDataForStation(SectorEntityToken target) {
        ClusterEntity data = new ClusterEntity(null);
        data.type = EntityType.STATION;
        data.primary = target;
        data.cluster = cluster;
        if (target.getContainingLocation() instanceof StarSystemAPI)
            data.starSystem = (StarSystemAPI) target.getContainingLocation();
        if (target instanceof CampaignTerrainAPI) {
            data.terrain = (CampaignTerrainAPI) target;
            data.primary = target.getOrbitFocus();
        }
        data.name = getStationName(data.primary, data.terrain);
        if (target instanceof PlanetAPI) data.planetType = ((PlanetAPI) target).getTypeId();
        alreadyUsedStationNames.add(data.name);
        return data;
    }

    public static boolean isTerrainNearObstruction(SectorEntityToken entity, StarSystemAPI system) {
        List<SectorEntityToken> toCheck = new ArrayList<SectorEntityToken>();
        toCheck.addAll(system.getJumpPoints());
        toCheck.addAll(system.getPlanets());
        toCheck.addAll(system.getEntitiesWithTag(Tags.OBJECTIVE));
        toCheck.addAll(system.getEntitiesWithTag(Tags.STABLE_LOCATION));

        for (SectorEntityToken other : toCheck) {
            float dx = entity.getLocation().x - other.getLocation().x;
            float dy = entity.getLocation().y - other.getLocation().y;
            if (dx * dx + dy * dy < NEARBY_ENTITY_CHECK_DIST_SQ) return true;
        }
        return false;
    }

    /** Finds spots for free stations and prepares their entity data; they're created once a faction is picked. */
    protected void prepFreeStations() {
        WeightedRandomPicker<SectorEntityToken> picker = new WeightedRandomPicker<SectorEntityToken>(random);

        for (StarSystemAPI system : populatedSystems) {
            for (PlanetAPI planet : system.getPlanets()) {
                // no stations directly orbiting a star (asteroid belts and such are handled below)
                if (planet.isStar()) continue;

                boolean allow = true;
                for (PlanetAPI maybeNearbyPlanet : system.getPlanets()) {
                    ClusterEntity entity = procGenEntitiesByToken.get(maybeNearbyPlanet);
                    if (entity == null) continue;
                    if (!populatedPlanets.contains(entity)) continue;

                    if (maybeNearbyPlanet == planet || Misc.getDistance(planet, maybeNearbyPlanet) < 2000) {
                        allow = false;
                        break;
                    }
                }
                if (!allow) continue;

                if (planet.isGasGiant()) picker.add(planet, 8); // helps us get volatiles
            }
            for (CampaignTerrainAPI terrain : system.getTerrainCopy()) {
                if (!isStationTerrain(terrain, system)) continue;
                picker.add(terrain, 2);
            }
        }

        int count = 0;
        while (count < numStations && !picker.isEmpty()) {
            SectorEntityToken target = picker.pickAndRemove();
            StarSystemAPI loc = (StarSystemAPI) target.getContainingLocation();
            if (marketsBySystem.get(loc).size() >= MAX_MARKETS_PER_SYSTEM) continue;

            ClusterEntity station = createEntityDataForStation(target);
            stations.add(station);
            marketsBySystem.get(loc).add(station);
            count++;
        }
    }

    // =========================================================================
    // factions

    protected float getDistScore(ClusterEntity candidate, List<ClusterEntity> existingHQs) {
        float score = 0;
        SectorEntityToken ent = candidate.entity;
        if (ent == null) ent = candidate.primary;
        for (ClusterEntity hq : existingHQs) {
            if (ent.getContainingLocation() == hq.entity.getContainingLocation()) return 0.0001f;

            Vector2f a = ent.getLocationInHyperspace();
            Vector2f b = hq.entity.getLocationInHyperspace();
            float distSq = (a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y);
            score += (float) Math.pow(distSq, 0.25f);
        }
        return score;
    }

    /**
     * Wayfarer: how suitable a planet is for a capital. Nexerelin took the first (shuffled) candidate, so capitals often
     * ended up on tiny, hostile rocks next to better worlds.
     */
    protected float getHQWeight(ClusterEntity candidate) {
        float weight = Math.max(candidate.desirability + 1f, 0.1f);
        if (candidate.type == EntityType.MOON) weight *= HQ_MOON_MULT;
        if (candidate.entity.getRadius() < SMALL_BODY_RADIUS) weight *= HQ_SMALL_BODY_MULT;
        return weight;
    }

    /**
     * Wayfarer: the first capital is a weighted pick from the best FIRST_HQ_TOP_CANDIDATES candidates, the others the
     * best mix of distance from existing HQs and suitability. Nexerelin took the first (shuffled) candidate, then
     * distance only.
     */
    protected ClusterEntity pickHQ(List<ClusterEntity> candidates, List<ClusterEntity> existingHQs) {
        if (existingHQs.isEmpty()) {
            List<ClusterEntity> sorted = new ArrayList<ClusterEntity>(candidates);
            Collections.sort(sorted, new Comparator<ClusterEntity>() {
                public int compare(ClusterEntity e1, ClusterEntity e2) {
                    return Float.compare(getHQWeight(e2), getHQWeight(e1));
                }
            });
            WeightedRandomPicker<ClusterEntity> picker = new WeightedRandomPicker<ClusterEntity>(random);
            for (ClusterEntity candidate : sorted.subList(0, Math.min(FIRST_HQ_TOP_CANDIDATES, sorted.size()))) {
                picker.add(candidate, getHQWeight(candidate));
            }
            return picker.pick();
        }
        ClusterEntity best = null;
        float bestScore = -1;
        for (ClusterEntity candidate : candidates) {
            float score = getDistScore(candidate, existingHQs) * getHQWeight(candidate);
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    /** The candidate closest to the faction's HQ. */
    protected ClusterEntity pickMarketCloseToHQ(String factionId, List<ClusterEntity> candidates, ClusterEntity hq) {
        // Wayfarer: factions without an HQ in the cluster just take the next (shuffled) candidate. Nexerelin used the
        // sector center as the HQ location for them.
        if (ClusterFactionConfig.get(factionId).pirate || factionId.equals(Factions.INDEPENDENT) || hq == null)
            return candidates.get(0);

        Vector2f hqLoc = hq.entity.getContainingLocation().getLocation();
        ClusterEntity best = null;
        float bestScore = 0;
        for (ClusterEntity candidate : candidates) {
            Vector2f loc = candidate.starSystem.getLocation();
            float score = (float) Math.sqrt(20000 / Math.max(1f, Misc.getDistance(loc, hqLoc)));
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    /** Assigns the cluster's populated planets and stations to factions. */
    protected void populateSector(boolean forcePirates) {
        List<String> shareFactions = cluster.shareFactions;

        // Wayfarer: counts start at 0 for every cluster. Nexerelin counts every market already in the economy, which
        // would take the HQs away from later clusters.
        Map<String, Integer> factionPlanetCount = new LinkedHashMap<String, Integer>();
        Map<String, Integer> factionStationCount = new LinkedHashMap<String, Integer>();
        for (String factionId : shareFactions) {
            factionPlanetCount.put(factionId, 0);
            factionStationCount.put(factionId, 0);
        }

        List<ClusterEntity> populatedPlanetsCopy = new ArrayList<ClusterEntity>(populatedPlanets);
        List<ClusterEntity> stationsCopy = new ArrayList<ClusterEntity>(stations);
        Collections.sort(populatedPlanetsCopy, DESIRABILITY_COMPARATOR);
        Collections.shuffle(populatedPlanetsCopy, random);
        Collections.shuffle(stationsCopy, random);

        List<ClusterEntity> unassignedEntities = new ArrayList<ClusterEntity>(populatedPlanetsCopy);
        unassignedEntities.addAll(stationsCopy);

        List<ClusterEntity> existingHQs = new ArrayList<ClusterEntity>();
        Map<String, ClusterEntity> existingHQsByFaction = new LinkedHashMap<String, ClusterEntity>();

        // HQs
        for (String factionId : cluster.hqFactions) {
            if (populatedPlanetsCopy.isEmpty()) {
                log.warn("Wayfarer: no planet left for the " + factionId + " capital in cluster " + cluster.name);
                break;
            }
            ClusterEntity hq = pickHQ(getHQCandidates(populatedPlanetsCopy), existingHQs);
            populatedPlanetsCopy.remove(hq);
            hq.isHQ = true;
            marketSetup.initMarket(hq, factionId);
            increment(factionPlanetCount, factionId);
            unassignedEntities.remove(hq);
            existingHQs.add(hq);
            existingHQsByFaction.put(factionId, hq);
        }

        // Wayfarer: guarantees before the pirates and the shares. Every capital's system gets a second market of the
        // capital's faction, and every HQ faction gets at least MIN_HQ_FACTION_MARKETS markets in the cluster, the
        // ones beyond the capital's system in other systems. Markets from the shares later can land anywhere. If the
        // picked planets run out, unpicked planets and new station spots are used.
        for (Map.Entry<String, ClusterEntity> entry : existingHQsByFaction.entrySet()) {
            String factionId = entry.getKey();
            ClusterEntity hq = entry.getValue();
            ClusterEntity second = takeEntityInSystem(hq.starSystem, populatedPlanetsCopy, stationsCopy);
            if (second == null) {
                log.warn("Wayfarer: no spot for a second " + factionId + " market in " + hq.starSystem.getName());
                continue;
            }
            assignGuaranteed(second, factionId, populatedPlanetsCopy, stationsCopy, unassignedEntities, factionPlanetCount, factionStationCount);
        }
        for (Map.Entry<String, ClusterEntity> entry : existingHQsByFaction.entrySet()) {
            String factionId = entry.getKey();
            ClusterEntity hq = entry.getValue();
            while (factionPlanetCount.get(factionId) + factionStationCount.get(factionId) < MIN_HQ_FACTION_MARKETS) {
                ClusterEntity next = takeEntityOutsideHQSystem(factionId, hq, populatedPlanetsCopy, stationsCopy);
                if (next == null) {
                    log.warn("Wayfarer: no spot for a " + factionId + " market outside its capital's system in cluster " + cluster.name);
                    break;
                }
                assignGuaranteed(next, factionId, populatedPlanetsCopy, stationsCopy, unassignedEntities, factionPlanetCount, factionStationCount);
            }
        }

        // pirate presence in some star systems
        Set<StarSystemAPI> systemsWithPirates = new LinkedHashSet<StarSystemAPI>();
        boolean placedPirates = false;
        List<ClusterEntity> toRemove = new ArrayList<ClusterEntity>();
        Collections.shuffle(unassignedEntities, random);
        for (ClusterEntity entity : unassignedEntities) {
            if (systemsWithPirates.size() == populatedSystems.size()) break;
            if (systemsWithPirates.contains(entity.starSystem)) continue;

            // Wayfarer: no forced pick here, forcePirates only acts below if the rolls placed none
            if (random.nextFloat() > FORCE_PIRATES_IN_SYSTEM_CHANCE) {
                systemsWithPirates.add(entity.starSystem); // don't actually have pirates, but skip the system
                continue;
            }

            initPirates(entity, populatedPlanetsCopy, stationsCopy);
            toRemove.add(entity);
            systemsWithPirates.add(entity.starSystem);
            placedPirates = true;
        }
        unassignedEntities.removeAll(toRemove);
        if (forcePirates && !placedPirates) {
            if (unassignedEntities.isEmpty()) {
                log.warn("Wayfarer: no spot left for the guaranteed pirates in cluster " + cluster.name);
            } else {
                initPirates(unassignedEntities.remove(0), populatedPlanetsCopy, stationsCopy);
            }
        }

        // remaining planets, with shares based on spawn weight
        Map<String, Float> factionShare = new LinkedHashMap<String, Float>();
        float totalShare = 0;
        for (String factionId : shareFactions) {
            float share = ClusterFactionConfig.get(factionId).marketSpawnWeight;
            totalShare += share;
            factionShare.put(factionId, share);
        }

        int remainingPlanets = populatedPlanetsCopy.size();
        for (String factionId : shareFactions) {
            int num = (int) (remainingPlanets * (factionShare.get(factionId) / totalShare) + 0.5);
            // Wayfarer: every faction in the cluster gets at least one market
            num = Math.max(num, 1);
            for (int i = factionPlanetCount.get(factionId); i < num; i++) {
                if (populatedPlanetsCopy.isEmpty()) break;
                ClusterEntity habitable = pickMarketFor(factionId, populatedPlanetsCopy, existingHQsByFaction.get(factionId));
                if (habitable == null) break;
                populatedPlanetsCopy.remove(habitable);
                unassignedEntities.remove(habitable);
                initMarket(habitable, factionId);
                increment(factionPlanetCount, factionId);
            }
            if (populatedPlanetsCopy.isEmpty()) break;
        }

        // hand out any unassigned planets with a rotating faction picker
        WeightedRandomPicker<String> factionPicker = new WeightedRandomPicker<String>(random);
        for (ClusterEntity planet : populatedPlanetsCopy) {
            String factionId = pickLeftoverFaction(factionPicker, shareFactions, planet);
            initMarket(planet, factionId);
            unassignedEntities.remove(planet);
        }

        // stations
        int remainingStations = stationsCopy.size();
        for (String factionId : shareFactions) {
            if (stationsCopy.isEmpty()) break;
            int numStationsForFaction = (int) (remainingStations * (factionShare.get(factionId) / totalShare) + 0.5);
            for (int i = factionStationCount.get(factionId); i < numStationsForFaction; i++) {
                if (stationsCopy.isEmpty()) break;
                ClusterEntity station = pickMarketFor(factionId, stationsCopy, existingHQsByFaction.get(factionId));
                if (station == null) break;
                stationsCopy.remove(station);
                unassignedEntities.remove(station);
                createStation(station, factionId);
                increment(factionStationCount, factionId);
            }
        }

        for (ClusterEntity station : stationsCopy) {
            String factionId = pickLeftoverFaction(factionPicker, shareFactions, station);
            createStation(station, factionId);
        }
    }

    protected void initPirates(ClusterEntity entity, List<ClusterEntity> planetsCopy, List<ClusterEntity> stationsCopy) {
        if (entity.type == EntityType.PLANET || entity.type == EntityType.MOON) {
            marketSetup.initMarket(entity, Factions.PIRATES);
            planetsCopy.remove(entity);
        } else {
            marketSetup.createStation(entity, Factions.PIRATES);
            stationsCopy.remove(entity);
        }
    }

    public boolean hasPirates() {
        for (ClusterEntity entity : cluster.markets) {
            if (Factions.PIRATES.equals(entity.market.getFactionId())) return true;
        }
        return false;
    }

    // =========================================================================
    // Wayfarer: guaranteed markets for the HQ factions

    /** Planets whose system has room for a second market, so the capital's faction can get one there. */
    protected List<ClusterEntity> getHQCandidates(List<ClusterEntity> candidates) {
        List<ClusterEntity> result = new ArrayList<ClusterEntity>();
        for (ClusterEntity candidate : candidates) {
            if (hasRoomForSecondMarket(candidate, candidates)) result.add(candidate);
        }
        return result.isEmpty() ? candidates : result;
    }

    protected boolean hasRoomForSecondMarket(ClusterEntity hq, List<ClusterEntity> candidates) {
        for (ClusterEntity other : candidates) {
            if (other != hq && other.starSystem == hq.starSystem) return true;
        }
        for (ClusterEntity other : stations) {
            if (other.starSystem == hq.starSystem) return true;
        }
        for (ClusterEntity other : planets) {
            if (other != hq && other.starSystem == hq.starSystem && !populatedPlanets.contains(other)
                    && other.primary != hq.entity && hq.primary != other.entity) return true;
        }
        return !findStationTargets(hq.starSystem).isEmpty();
    }

    /** A picked planet or station in the system, else an unpicked planet, else a new station spot; null if none. */
    protected ClusterEntity takeEntityInSystem(StarSystemAPI system, List<ClusterEntity> planetsCopy, List<ClusterEntity> stationsCopy) {
        ClusterEntity best = null;
        for (ClusterEntity candidate : planetsCopy) {
            if (candidate.starSystem != system) continue;
            if (best == null || candidate.desirability > best.desirability) best = candidate;
        }
        if (best != null) return best;

        for (ClusterEntity candidate : stationsCopy) {
            if (candidate.starSystem == system) return candidate;
        }

        ClusterEntity extra = pickUnpopulatedPlanet(system, null, null);
        if (extra != null) return addExtraPlanet(extra);

        List<SectorEntityToken> targets = findStationTargets(system);
        if (!targets.isEmpty()) return addExtraStation(targets.get(0));
        return null;
    }

    /**
     * In another system than the HQ's, closest to it: a picked planet, else a planned station, else an unpicked planet,
     * else a new station spot; null if none.
     */
    protected ClusterEntity takeEntityOutsideHQSystem(String factionId, ClusterEntity hq, List<ClusterEntity> planetsCopy, List<ClusterEntity> stationsCopy) {
        StarSystemAPI hqSystem = hq.starSystem;

        List<ClusterEntity> planetsElsewhere = new ArrayList<ClusterEntity>();
        for (ClusterEntity candidate : planetsCopy) {
            if (candidate.starSystem != hqSystem) planetsElsewhere.add(candidate);
        }
        if (!planetsElsewhere.isEmpty()) return pickMarketCloseToHQ(factionId, planetsElsewhere, hq);

        List<ClusterEntity> stationsElsewhere = new ArrayList<ClusterEntity>();
        for (ClusterEntity candidate : stationsCopy) {
            if (candidate.starSystem != hqSystem) stationsElsewhere.add(candidate);
        }
        if (!stationsElsewhere.isEmpty()) return pickMarketCloseToHQ(factionId, stationsElsewhere, hq);

        ClusterEntity extra = pickUnpopulatedPlanet(null, hq, hqSystem);
        if (extra != null) return addExtraPlanet(extra);

        StarSystemAPI closest = null;
        List<SectorEntityToken> closestTargets = null;
        float minDist = Float.MAX_VALUE;
        for (StarSystemAPI system : marketsBySystem.keySet()) {
            if (system == hqSystem) continue;
            List<SectorEntityToken> targets = findStationTargets(system);
            if (targets.isEmpty()) continue;
            float dist = Misc.getDistance(system.getLocation(), hqSystem.getLocation());
            if (dist < minDist) {
                minDist = dist;
                closest = system;
                closestTargets = targets;
            }
        }
        if (closest != null) return addExtraStation(closestTargets.get(0));
        return null;
    }

    /**
     * The most desirable unpicked planet in the given system, or else the one closest to the HQ outside the excluded
     * system, that doesn't share a planet-moon pair with a populated planet.
     */
    protected ClusterEntity pickUnpopulatedPlanet(StarSystemAPI system, ClusterEntity closestTo, StarSystemAPI excludeSystem) {
        ClusterEntity best = null;
        float bestScore = -Float.MAX_VALUE;
        for (ClusterEntity candidate : planets) {
            if (populatedPlanets.contains(candidate)) continue;
            if (system != null && candidate.starSystem != system) continue;
            if (excludeSystem != null && candidate.starSystem == excludeSystem) continue;
            if (pairedWithPopulated(candidate)) continue;
            float score = candidate.desirability;
            if (closestTo != null) score = -Misc.getDistance(candidate.starSystem.getLocation(), closestTo.starSystem.getLocation());
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    protected boolean pairedWithPopulated(ClusterEntity candidate) {
        for (ClusterEntity populated : populatedPlanets) {
            if (populated.primary == candidate.entity || candidate.primary == populated.entity) return true;
        }
        return false;
    }

    protected ClusterEntity addExtraPlanet(ClusterEntity planet) {
        populatedPlanets.add(planet);
        populatedSystems.add(planet.starSystem);
        marketsBySystem.get(planet.starSystem).add(planet);
        return planet;
    }

    protected ClusterEntity addExtraStation(SectorEntityToken target) {
        ClusterEntity station = createEntityDataForStation(target);
        stations.add(station);
        populatedSystems.add(station.starSystem);
        marketsBySystem.get(station.starSystem).add(station);
        return station;
    }

    /** Gas giants and star-orbiting belts, rings and fields in the system that have no station yet. */
    protected List<SectorEntityToken> findStationTargets(StarSystemAPI system) {
        Set<SectorEntityToken> used = new LinkedHashSet<SectorEntityToken>();
        for (ClusterEntity station : stations) {
            used.add(station.terrain != null ? station.terrain : station.primary);
        }

        List<SectorEntityToken> result = new ArrayList<SectorEntityToken>();
        for (PlanetAPI planet : system.getPlanets()) {
            if (planet.isGasGiant() && !used.contains(planet)) result.add(planet);
        }
        for (CampaignTerrainAPI terrain : system.getTerrainCopy()) {
            if (!used.contains(terrain) && isStationTerrain(terrain, system)) result.add(terrain);
        }
        return result;
    }

    /**
     * Star-orbiting belts, rings and fields away from obstructions. Wayfarer: not accretion disks (ring terrain around
     * black holes), stations there pull fleets too close to the black hole.
     */
    protected boolean isStationTerrain(CampaignTerrainAPI terrain, StarSystemAPI system) {
        if (!ALLOWED_STATION_TERRAIN.contains(terrain.getType())) return false;
        if (terrain.hasTag(Tags.ACCRETION_DISK)) return false;
        if (terrain.getType().equals(Terrain.ASTEROID_FIELD) && isTerrainNearObstruction(terrain, system)) return false;
        SectorEntityToken orbitFocus = terrain.getOrbitFocus();
        return orbitFocus instanceof PlanetAPI && ((PlanetAPI) orbitFocus).isStar();
    }

    protected void assignGuaranteed(ClusterEntity entity, String factionId, List<ClusterEntity> planetsCopy,
                                    List<ClusterEntity> stationsCopy, List<ClusterEntity> unassignedEntities,
                                    Map<String, Integer> factionPlanetCount, Map<String, Integer> factionStationCount) {
        if (entity.type == EntityType.STATION) {
            stationsCopy.remove(entity);
            createStation(entity, factionId);
            increment(factionStationCount, factionId);
        } else {
            planetsCopy.remove(entity);
            initMarket(entity, factionId);
            increment(factionPlanetCount, factionId);
        }
        unassignedEntities.remove(entity);
    }

    // =========================================================================
    // Wayfarer: independents only settle in systems another faction already has, and stay smaller than the largest
    // major faction market there (pirates and the Path don't count as major). Independents come last in the share
    // order, so the other factions are placed first.

    protected static final int NOT_ELIGIBLE = -1;

    /** The largest size an independent market in the system may have, or NOT_ELIGIBLE. */
    protected int getIndependentSizeCap(StarSystemAPI system) {
        boolean hasOtherFaction = false;
        int largestMajor = 0;
        for (MarketAPI market : Misc.getMarketsInLocation(system)) {
            String factionId = market.getFactionId();
            if (factionId.equals(Factions.INDEPENDENT)) continue;
            hasOtherFaction = true;
            if (!ClusterFactionConfig.get(factionId).pirate) largestMajor = Math.max(largestMajor, market.getSize());
        }
        if (!hasOtherFaction) return NOT_ELIGIBLE;
        return largestMajor > 0 ? largestMajor - 1 : Integer.MAX_VALUE;
    }

    protected boolean isEligible(String factionId, ClusterEntity entity) {
        return !factionId.equals(Factions.INDEPENDENT) || getIndependentSizeCap(entity.starSystem) != NOT_ELIGIBLE;
    }

    /** Like pickMarketCloseToHQ, but independents only take candidates they're eligible for (null if none). */
    protected ClusterEntity pickMarketFor(String factionId, List<ClusterEntity> candidates, ClusterEntity hq) {
        if (!factionId.equals(Factions.INDEPENDENT)) return pickMarketCloseToHQ(factionId, candidates, hq);
        for (ClusterEntity candidate : candidates) {
            if (isEligible(factionId, candidate)) return candidate;
        }
        return null;
    }

    protected String pickLeftoverFaction(WeightedRandomPicker<String> factionPicker, List<String> shareFactions, ClusterEntity entity) {
        for (int tries = 0; tries <= shareFactions.size() * 2; tries++) {
            if (factionPicker.isEmpty()) factionPicker.addAll(shareFactions);
            String factionId = factionPicker.pickAndRemove();
            if (isEligible(factionId, entity)) return factionId;
        }
        for (String factionId : shareFactions) {
            if (isEligible(factionId, entity)) return factionId;
        }
        throw new RuntimeException("Wayfarer: no faction can take " + entity.name + " in cluster " + cluster.name);
    }

    protected int getCappedSize(ClusterEntity entity, String factionId) {
        int size = marketSetup.getWantedMarketSize(entity, factionId);
        if (factionId.equals(Factions.INDEPENDENT)) {
            int cap = getIndependentSizeCap(entity.starSystem);
            if (cap != NOT_ELIGIBLE) size = Math.max(3, Math.min(size, cap));
        }
        return size;
    }

    protected void initMarket(ClusterEntity entity, String factionId) {
        marketSetup.initMarket(entity, factionId, getCappedSize(entity, factionId));
    }

    protected void createStation(ClusterEntity station, String factionId) {
        marketSetup.createStation(station, factionId, getCappedSize(station, factionId));
    }

    protected static void increment(Map<String, Integer> map, String key) {
        Integer current = map.get(key);
        map.put(key, current == null ? 1 : current + 1);
    }

    /** Picks a capital for each populated system: an HQ if it has one, otherwise the largest market. */
    protected void setCapitals() {
        for (StarSystemAPI system : populatedSystems) {
            ClusterEntity capital = null;
            for (ClusterEntity market : marketsBySystem.get(system)) {
                if (market.market == null || market.market.isPlanetConditionMarketOnly()) continue;
                if (capital == null) capital = market;
                else if (market.isHQ && !capital.isHQ || market.market.getSize() > capital.market.getSize())
                    capital = market;
            }
            if (capital == null) continue;
            capital.isCapital = true;
            capitalsBySystem.put(system, capital);
        }
    }

    public Set<StarSystemAPI> getPopulatedSystems() {
        return populatedSystems;
    }

    protected static final Comparator<ClusterEntity> DESIRABILITY_COMPARATOR = new Comparator<ClusterEntity>() {
        public int compare(ClusterEntity e1, ClusterEntity e2) {
            if (e1.desirability > e2.desirability) return -1;
            else if (e2.desirability > e1.desirability) return 1;
            else return e1.name.compareTo(e2.name);
        }
    };
}
