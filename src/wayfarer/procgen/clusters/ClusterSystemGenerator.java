/*
 * Based on ExerelinCoreSystemGenerator from Nexerelin by Histidine (https://github.com/Histidine91/Nexerelin),
 * used with permission. The overridden methods start from the 0.98.5a-RC9 StarSystemGenerator. Changes for Wayfarer
 * are marked with "Wayfarer:" comments.
 * See LICENSE.txt for Nexerelin's MIT license notice.
 */
package wayfarer.procgen.clusters;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignTerrainAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.PlanetSpecAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.procgen.AgeGenDataSpec;
import com.fs.starfarer.api.impl.campaign.procgen.CategoryGenDataSpec;
import com.fs.starfarer.api.impl.campaign.procgen.Constellation;
import com.fs.starfarer.api.impl.campaign.procgen.ConstellationGen;
import com.fs.starfarer.api.impl.campaign.ids.Terrain;
import com.fs.starfarer.api.impl.campaign.procgen.NameAssigner;
import com.fs.starfarer.api.impl.campaign.procgen.NameGenData;
import com.fs.starfarer.api.impl.campaign.procgen.NebulaEditor;
import com.fs.starfarer.api.impl.campaign.procgen.ProcgenUsedNames;
import com.fs.starfarer.api.impl.campaign.procgen.StarAge;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.TerrainGenDataSpec;
import com.fs.starfarer.api.impl.campaign.procgen.themes.BaseThemeGenerator;
import com.fs.starfarer.api.impl.campaign.terrain.HyperspaceTerrainPlugin;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/** Generates one cluster constellation: more planets than vanilla, weighted towards habitable worlds, no pulsars. */
public class ClusterSystemGenerator extends StarSystemGenerator {

    public static final int MIN_ORBITS = 4;
    public static final int MAX_ORBITS = 9;
    public static final int MAX_STAR_TRIES = 50;
    /** Category weight multipliers for orbits around the star: fewer empty orbits, more belts and rings. */
    public static final float NOTHING_STAR_ORBIT_MULT = 0.25f;
    public static final float RINGS_STAR_ORBIT_MULT = 2f;
    /**
     * On top of Nexerelin's x2: about 0.21 gas giants per star orbit instead of 0.14, so clusters average the core's
     * ~1.2 gas giants per system despite having fewer planets and more red dwarfs (which halve the giant weight).
     */
    public static final float GIANT_STAR_ORBIT_MULT = 1.75f;
    /** Smallest gap between star orbits that gets the guaranteed asteroid belt. */
    public static final float MIN_BELT_GAP = 900f;
    public static final float BELT_GAP_PAD = 200f;
    /** Moons that hit vanilla's MIN_MOON_RADIUS get a random radius down to this instead. */
    public static final float MIN_CLAMPED_MOON_RADIUS = 40f;

    public ClusterSystemGenerator(CustomConstellationParams params) {
        super(params);
    }

    /** Picks a new nebula and background for the next star, so systems in one cluster can differ. */
    protected void regenerate() {
        this.constellationAge = params.age;

        if (this.constellationAge == StarAge.ANY) {
            WeightedRandomPicker<StarAge> picker = new WeightedRandomPicker<StarAge>(random);
            picker.add(StarAge.AVERAGE);
            picker.add(StarAge.OLD);
            picker.add(StarAge.YOUNG);
            this.constellationAge = picker.pick();
        }

        constellationAgeData = (AgeGenDataSpec) Global.getSettings().getSpec(AgeGenDataSpec.class, constellationAge.name(), true);

        pickNebulaAndBackground();
    }

    @Override
    public Constellation generate() {
        lagrangeParentMap = new LinkedHashMap<SectorEntityToken, PlanetAPI>();
        allNameableEntitiesAdded = new LinkedHashMap<SectorEntityToken, List<SectorEntityToken>>();

        Vector2f loc = new Vector2f(params.location);

        pickNebulaAndBackground();

        List<StarSystemAPI> systems = new ArrayList<StarSystemAPI>();
        int stars = (int) Math.round(getNormalRandom(params.minStars, params.maxStars));
        if (params.numStars > 0) stars = params.numStars;

        // Wayfarer (from Nexerelin): a new nebula and background after every star
        for (int i = 0; i < stars; i++) {
            generateSystem(new Vector2f(0, 0));
            if (system != null) {
                systems.add(system);
                if (!NEBULA_NONE.equals(nebulaType)) {
                    system.setAge(starAge);
                    system.setHasSystemwideNebula(true);
                }
                // Wayfarer: other mods treat the clusters as hand-made systems
                system.setProcgen(false);
                varyClampedMoonRadii(system);
            }
            regenerate();
        }

        ConstellationGen.SpringSystem springs = ConstellationGen.doConstellationLayout(systems, random, loc);
        Global.getSector().getHyperspace().updateAllOrbits();

        HyperspaceTerrainPlugin plugin = (HyperspaceTerrainPlugin) Misc.getHyperspaceTerrain().getPlugin();
        NebulaEditor editor = new NebulaEditor(plugin);

        float minRadius = plugin.getTileSize() * 2f;
        for (StarSystemAPI curr : systems) {
            // Wayfarer: vanilla's full radius (Nexerelin clears half of it)
            float radius = curr.getMaxRadiusInHyperspace();
            editor.clearArc(curr.getLocation().x, curr.getLocation().y, 0, radius + minRadius * 0.5f, 0, 360f);
            editor.clearArc(curr.getLocation().x, curr.getLocation().y, 0, radius + minRadius, 0, 360f, 0.25f);
        }

        for (ConstellationGen.SpringConnection conn : springs.connections) {
            if (!conn.pull) continue;
            float r1 = ((StarSystemAPI) conn.from.custom).getMaxRadiusInHyperspace();
            float r2 = ((StarSystemAPI) conn.to.custom).getMaxRadiusInHyperspace();
            float dist = Misc.getDistance(conn.from.loc, conn.to.loc);

            float radius = Math.max(0, dist * 0.67f - r1 - r2);

            Vector2f diff = Vector2f.sub(conn.to.loc, conn.from.loc, new Vector2f());
            float x = conn.from.loc.x + diff.x * 0.33f;
            float y = conn.from.loc.y + diff.y * 0.33f;
            editor.clearArc(x, y, 0, radius + minRadius * 1f, 0, 360f);
            editor.clearArc(x, y, 0, radius + minRadius * 2f, 0, 360f, 0.25f);

            x = conn.from.loc.x + diff.x * 0.67f;
            y = conn.from.loc.y + diff.y * 0.67f;
            editor.clearArc(x, y, 0, radius + minRadius * 1f, 0, 360f);
            editor.clearArc(x, y, 0, radius + minRadius * 2f, 0, 360f, 0.25f);
        }

        // Wayfarer (from Nexerelin): always a normal constellation (vanilla makes it a nebula if one was picked)
        Constellation c = new Constellation(Constellation.ConstellationType.NORMAL, StarAge.ANY);
        c.getSystems().addAll(systems);
        c.setLagrangeParentMap(lagrangeParentMap);
        c.setAllEntitiesAdded(allNameableEntitiesAdded);

        // Wayfarer (from Nexerelin): always special names (vanilla 0.37). Nexerelin's gate and objective step is done by
        // ClusterGenerator through ClusterThemeHelper
        NameAssigner namer = new NameAssigner(c);
        namer.setSpecialNamesProbability(1f);
        namer.assignNames(params.name, params.secondaryName);
        renameSimilarNames(systems, namer);

        for (SectorEntityToken entity : allNameableEntitiesAdded.keySet()) {
            if (entity instanceof PlanetAPI && entity.getMarket() != null) {
                entity.getMarket().setName(entity.getName());
            }
        }

        for (StarSystemAPI system : systems) {
            system.setConstellation(c);
        }

        return c;
    }

    /** Wayfarer: half of vanilla's moons sit at exactly MIN_MOON_RADIUS (a clamp in addPlanet). */
    protected void varyClampedMoonRadii(StarSystemAPI system) {
        for (PlanetAPI planet : system.getPlanets()) {
            if (!planet.isMoon() || planet.getRadius() != MIN_MOON_RADIUS) continue;
            planet.setRadius(MIN_CLAMPED_MOON_RADIUS + (MIN_MOON_RADIUS - MIN_CLAMPED_MOON_RADIUS) * random.nextFloat());
        }
    }

    // =========================================================================
    // Wayfarer: names too close to existing ones (Samarat next to the core's Samarra, Bradoc and Brador in one cluster)

    public static final int MAX_RENAME_TRIES = 10;
    /** Rerolls for a multi-word planet or moon name; after that a multi-word name is kept, so names don't run out. */
    public static final int MULTI_WORD_REROLLS = 2;
    public static final int MIN_WORD_LENGTH = 5;

    /**
     * Gives stars, planets and moons a new special name if it's too close to a name in the sector or the cluster, and
     * rerolls multi-word planet and moon names up to MULTI_WORD_REROLLS times.
     */
    protected void renameSimilarNames(List<StarSystemAPI> systems, NameAssigner namer) {
        List<String> existing = new ArrayList<String>();
        for (StarSystemAPI other : Global.getSector().getStarSystems()) {
            if (systems.contains(other)) continue;
            existing.add(other.getBaseName());
            for (PlanetAPI planet : other.getPlanets()) {
                existing.add(planet.getName());
            }
        }

        List<String> taken = new ArrayList<String>();
        for (Map.Entry<SectorEntityToken, List<SectorEntityToken>> entry : allNameableEntitiesAdded.entrySet()) {
            if (!(entry.getKey() instanceof PlanetAPI)) continue;
            PlanetAPI planet = (PlanetAPI) entry.getKey();
            String tag = planet.isStar() ? NameGenData.TAG_STAR : planet.isMoon() ? NameGenData.TAG_MOON : NameGenData.TAG_PLANET;

            String name = planet.getName();
            // planets and moons become market names: up to MULTI_WORD_REROLLS rerolls for a multi-word name
            int multiWordRerolls = planet.isStar() ? 0 : MULTI_WORD_REROLLS;
            for (int tries = 0; tries < MAX_RENAME_TRIES; tries++) {
                boolean reroll = multiWordRerolls > 0 && isMultiWord(name);
                if (!reroll && !isSimilarToAny(name, existing) && !isSimilarToAny(name, taken)) break;
                if (reroll) multiWordRerolls--;
                ProcgenUsedNames.NamePick pick = ProcgenUsedNames.pickName(tag, null, null);
                if (pick == null) break;
                if (!pick.spec.isReusable()) ProcgenUsedNames.notifyUsed(pick.nameWithRomanSuffixIfAny);
                name = pick.nameWithRomanSuffixIfAny;
            }
            if (!name.equals(planet.getName())) rename(planet, entry.getValue(), name, namer);
            taken.add(name);
        }
    }

    /** What NameAssigner.assignSpecialNames does with a picked name, plus terrain that was named after the old one. */
    protected void rename(PlanetAPI planet, List<SectorEntityToken> sameName, String name, NameAssigner namer) {
        String oldName = planet.getName();
        StarSystemAPI planetSystem = planet.getStarSystem();
        for (SectorEntityToken entity : sameName) {
            entity.setName(name);
            if (entity.getMarket() != null) entity.getMarket().setName(name);
            if (entity instanceof CampaignTerrainAPI) ((CampaignTerrainAPI) entity).getPlugin().setTerrainName(name);
            namer.updateJumpPointNameFor(entity);
        }
        if (planetSystem.getStar() == planet) planetSystem.setBaseName(name);

        for (CampaignTerrainAPI terrain : planetSystem.getTerrainCopy()) {
            String terrainName = terrain.getName();
            if (terrainName == null || !terrainName.contains(oldName)) continue;
            terrainName = terrainName.replace(oldName, name);
            terrain.setName(terrainName);
            terrain.getPlugin().setTerrainName(terrainName);
        }
        namer.updateJumpPointDestinationNames(planetSystem);
    }

    public static boolean isMultiWord(String name) {
        return name.contains(" ") || name.contains("-");
    }

    protected static boolean isSimilarToAny(String name, List<String> others) {
        for (String other : others) {
            if (other != null && isSimilar(name, other)) return true;
        }
        return false;
    }

    /**
     * Whole names a letter or two apart (two from 6 letters on), or a word of MIN_WORD_LENGTH letters or more that's one
     * letter off another, or the start of it ("Third Bogota" and "Chird Bogotanma"). Shared whole words ("World") are fine.
     */
    protected static boolean isSimilar(String a, String b) {
        String lettersA = a.toLowerCase().replaceAll("[^a-z]", "");
        String lettersB = b.toLowerCase().replaceAll("[^a-z]", "");
        int maxDistance = Math.min(lettersA.length(), lettersB.length()) >= 6 ? 2 : 1;
        if (getEditDistance(lettersA, lettersB) <= maxDistance) return true;

        for (String wordA : a.toLowerCase().split("[^a-z]+")) {
            if (wordA.length() < MIN_WORD_LENGTH) continue;
            for (String wordB : b.toLowerCase().split("[^a-z]+")) {
                if (wordB.length() < MIN_WORD_LENGTH || wordA.equals(wordB)) continue;
                if (getEditDistance(wordA, wordB) <= 1 || wordA.startsWith(wordB) || wordB.startsWith(wordA)) return true;
            }
        }
        return false;
    }

    protected static int getEditDistance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] curr = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            curr[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] swap = prev;
            prev = curr;
            curr = swap;
        }
        return prev[b.length()];
    }

    // Wayfarer: only pulsars are rerolled. Black holes, nebulae, giants and dwarfs are allowed.
    @Override
    public PlanetSpecAPI pickStar(StarAge age) {
        PlanetSpecAPI spec = null;
        for (int tries = 0; tries < MAX_STAR_TRIES; tries++) {
            spec = super.pickStar(age);
            if (spec == null || !spec.isPulsar()) return spec;
        }
        return spec;
    }

    @Override
    public CategoryGenDataSpec pickCategory(GenContext context, String extraMult, boolean nothingOk) {
        String age = context.age;
        String starType = star != null ? star.getTypeId() : null;
        if (context.center instanceof PlanetAPI) {
            PlanetAPI star = (PlanetAPI) context.center;
            if (star.isStar()) starType = star.getTypeId();
        }

        String parentCategory = context.parentCategory;

        WeightedRandomPicker<CategoryGenDataSpec> picker = new WeightedRandomPicker<CategoryGenDataSpec>(random);
        Collection<CategoryGenDataSpec> categoryDataSpecs = Global.getSettings().getAllSpecs(CategoryGenDataSpec.class);
        for (CategoryGenDataSpec categoryData : categoryDataSpecs) {
            if (context.excludeCategories.contains(categoryData.getCategory())) continue;

            boolean catNothing = categoryData.getCategory().equals(CAT_NOTHING);
            if (!nothingOk && catNothing) continue;
            float weight = categoryData.getFrequency();
            if (age != null) weight *= categoryData.getMultiplier(age);
            if (starType != null) weight *= categoryData.getMultiplier(starType);
            if (parentCategory != null) weight *= categoryData.getMultiplier(parentCategory);
            for (String col : context.multipliers) {
                weight *= categoryData.getMultiplier(col);
            }
            if (extraMult != null) weight *= categoryData.getMultiplier(extraMult);

            // Wayfarer (from Nexerelin): prefer habitable worlds, and gas giants for their volatiles
            switch (categoryData.getCategory()) {
                case "cat_hab5":
                    weight *= 1.5f;
                    break;
                case "cat_hab4":
                    weight *= 2f;
                    break;
                case "cat_hab3":
                    weight *= 3f;
                    break;
                case "cat_hab2":
                    weight *= 2f;
                    break;
                case "cat_hab1":
                    weight *= 1.5f;
                    break;
                case "cat_giant":
                    weight *= 2f;
                    break;
            }

            // Wayfarer: around the star (not for moons, L-points or planets inside belts), empty orbits are rarer and
            // gas giants, belts and rings more common, closer to the core worlds
            boolean starOrbit = context.parent == null && context.lagrangeParent == null && extraMult == null;
            if (starOrbit && catNothing) weight *= NOTHING_STAR_ORBIT_MULT;
            if (starOrbit && categoryData.getCategory().equals(CAT_GIANT)) weight *= GIANT_STAR_ORBIT_MULT;
            if (starOrbit && categoryData.getCategory().equals("cat_terrain_rings")) {
                // no rings before the first planet, so a system can't end up as rings only
                weight *= context.generatedPlanets.isEmpty() ? 0f : RINGS_STAR_ORBIT_MULT;
            }

            if (weight > 0 && (catNothing || !isCategoryEmpty(categoryData, context, extraMult, nothingOk))) {
                picker.add(categoryData, weight);
            }
        }

        return picker.pick();
    }

    @Override
    protected GenResult addPlanetsAndTerrain(float maxOrbitRadius) {
        // Wayfarer: no hasOrbits roll (red dwarfs would come out empty 1 in 5 times)

        // Wayfarer (from Nexerelin): a fixed 4-9 orbits instead of the star's and age's ranges
        int numOrbits = (int) Math.round(getNormalRandom(MIN_ORBITS, MAX_ORBITS));

        float currentRadius = centerRadius + STARTING_RADIUS_STAR_BASE + STARTING_RADIUS_STAR_RANGE * random.nextFloat();

        GenContext context = new GenContext(this, system, systemCenter, starData,
                null, 0, starAge.name(), currentRadius, maxOrbitRadius, null, -1);

        if (systemType == StarSystemType.BINARY_CLOSE || systemType == StarSystemType.TRINARY_1CLOSE_1FAR) {
            context.multipliers.add(COL_BINARY);
        }
        if (systemType == StarSystemType.TRINARY_2CLOSE) {
            context.multipliers.add(COL_TRINARY);
        }

        // Wayfarer (from Nexerelin): the first orbit can't be empty (addOrbitingEntities allows "nothing" after it)
        GenResult result = addOrbitingEntities(context, numOrbits, false, true, false, false);
        result.context = context;
        // Wayfarer: almost every core system has an asteroid belt around its star
        if (systemType != StarSystemType.NEBULA) addBeltIfMissing(context, result);
        return result;
    }

    /**
     * Adds an asteroid belt around the system center through vanilla's belt plugin if there's none, in a random gap
     * between two orbits, or past the outermost one if there's no gap.
     */
    protected void addBeltIfMissing(GenContext context, GenResult result) {
        SectorEntityToken center = context.center;
        for (CampaignTerrainAPI terrain : system.getTerrainCopy()) {
            if (Terrain.ASTEROID_BELT.equals(terrain.getType()) && terrain.getOrbitFocus() == center) return;
        }

        TerrainGenDataSpec beltData = (TerrainGenDataSpec) Global.getSettings().getSpec(TerrainGenDataSpec.class, "asteroid_belt", false);
        float outer = BaseThemeGenerator.getOrbitalRadius(center);
        List<BaseThemeGenerator.OrbitGap> gaps = BaseThemeGenerator.findGaps(center, STARTING_RADIUS_STAR_BASE, outer, MIN_BELT_GAP);

        float start;
        if (!gaps.isEmpty()) {
            WeightedRandomPicker<BaseThemeGenerator.OrbitGap> picker = new WeightedRandomPicker<BaseThemeGenerator.OrbitGap>(random);
            for (BaseThemeGenerator.OrbitGap gap : gaps) {
                picker.add(gap, gap.end - gap.start);
            }
            BaseThemeGenerator.OrbitGap gap = picker.pick();
            // the plugin's belt is at most 500 wide
            float room = gap.end - gap.start - 2f * BELT_GAP_PAD - 500f;
            start = gap.start + BELT_GAP_PAD + Math.max(0f, room) * random.nextFloat();
        } else {
            start = outer + BELT_GAP_PAD + BASE_INCR * 0.5f;
        }

        float prevRadius = context.currentRadius;
        context.currentRadius = start;
        GenResult belt = addTerrain(context, beltData);
        context.currentRadius = prevRadius;
        if (belt == null) return;

        for (SectorEntityToken entity : belt.entities) {
            allNameableEntitiesAdded.put(entity, belt.entities);
        }
        result.orbitalWidth = Math.max(result.orbitalWidth, (start + belt.orbitalWidth) * 2f);
    }
}
