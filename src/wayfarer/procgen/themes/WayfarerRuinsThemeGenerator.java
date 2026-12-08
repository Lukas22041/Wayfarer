package wayfarer.procgen.themes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.ids.Entities;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.procgen.Constellation;
import com.fs.starfarer.api.impl.campaign.procgen.NameAssigner;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RuinsFleetRouteManager;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RuinsThemeGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.SalvageSpecialAssigner;
import com.fs.starfarer.api.impl.campaign.procgen.themes.SalvageSpecialAssigner.SpecialCreationContext;
import com.fs.starfarer.api.impl.campaign.procgen.themes.ThemeGenContext;
import com.fs.starfarer.api.impl.campaign.procgen.themes.Themes;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/**
 * Vanilla's RuinsThemeGenerator with a narrower constellation range scaled by the sector size, constellations
 * picked in random order instead of closest to the center first, and fewer empty secondary systems.
 *
 * generateForSector and populateNonMain are copies of vanilla's (0.98.5a), changes are marked with "Wayfarer:".
 * Re-sync them with vanilla after game updates.
 */
public class WayfarerRuinsThemeGenerator extends RuinsThemeGenerator {

    // Wayfarer: replaces vanilla's MIN/MAX_CONSTELLATIONS_WITH_RUINS (15 to 25), before scaling
    public static final int MIN_CONSTELLATIONS = 18;
    public static final int MAX_CONSTELLATIONS = 23;

    // Wayfarer: chance that a secondary system gets nothing beyond the special-system research station (vanilla 0.5)
    public static final float SECONDARY_SKIP_CHANCE = 0.33f;

    protected final float scale;

    public WayfarerRuinsThemeGenerator(float scale) {
        this.scale = scale;
    }

    @Override
    public void generateForSector(ThemeGenContext context, float allowedUnusedFraction) {

        float total = (float) (context.constellations.size() - context.majorThemes.size()) * allowedUnusedFraction;
        if (total <= 0) return;

        // Wayfarer: range of 18 to 23 constellations (vanilla 15 to 25), scaled by the sector size
        int num = (int) StarSystemGenerator.getNormalRandom(MIN_CONSTELLATIONS * scale, MAX_CONSTELLATIONS * scale);
        if (num > total) num = (int) total;


        List<Constellation> constellations = getSortedAvailableConstellations(context, false, new Vector2f(), null);
        // Wayfarer: random order instead of closest to the sector center first (vanilla: Collections.reverse(constellations))
        Collections.shuffle(constellations, random);

        float skipProb = CONSTELLATION_SKIP_PROB;
        if (total < num / (1f - skipProb)) {
            skipProb = 1f - (num / total);
        }
        skipProb = 0f;

        List<StarSystemData> ruinSystems = new ArrayList<StarSystemData>();

        if (DEBUG) System.out.println("\n\n\n");
        if (DEBUG) System.out.println("Generating systems with ruins");

        int count = 0;

        int numUsed = 0;
        for (int i = 0; i < num && i < constellations.size(); i++) {
            Constellation c = constellations.get(i);
            if (random.nextFloat() < skipProb) {
                if (DEBUG) System.out.println("Skipping constellation " + c.getName());
                continue;
            }

            List<StarSystemData> systems = new ArrayList<StarSystemData>();
            for (StarSystemAPI system : c.getSystems()) {
                StarSystemData data = computeSystemData(system);
                systems.add(data);
            }

            List<StarSystemData> mainCandidates = getSortedSystemsSuitedToBePopulated(systems);

            int numMain = 1 + random.nextInt(3);
            if (numMain > mainCandidates.size()) numMain = mainCandidates.size();
            if (numMain <= 0) {
                if (DEBUG) System.out.println("Skipping constellation " + c.getName() + ", no suitable main candidates");
                continue;
            }

            context.majorThemes.put(c, Themes.RUINS);
            numUsed++;

            if (DEBUG) System.out.println("Generating " + numMain + " main systems in " + c.getName());
            for (int j = 0; j < numMain; j++) {
                StarSystemData data = mainCandidates.get(j);
                populateMain(data);

                data.system.addTag(Tags.THEME_INTERESTING);
                data.system.addTag(Tags.THEME_RUINS);
                data.system.addTag(Tags.THEME_RUINS_MAIN);
                ruinSystems.add(data);

                RuinsFleetRouteManager fleets = new RuinsFleetRouteManager(data.system);
                data.system.addScript(fleets);

                if (!NameAssigner.isNameSpecial(data.system)) {
                    NameAssigner.assignSpecialNames(data.system);
                }
            }

            for (StarSystemData data : systems) {
                int index = mainCandidates.indexOf(data);
                if (index >= 0 && index < numMain) continue;

                populateNonMain(data);

                data.system.addTag(Tags.THEME_INTERESTING);
                data.system.addTag(Tags.THEME_RUINS);
                data.system.addTag(Tags.THEME_RUINS_SECONDARY);
                ruinSystems.add(data);
            }

            count++;
        }

        SpecialCreationContext specialContext = new SpecialCreationContext();
        specialContext.themeId = getThemeId();
        SalvageSpecialAssigner.assignSpecials(ruinSystems, specialContext);

        if (DEBUG) System.out.println("Finished generating systems with ruins\n\n\n\n\n");

    }

    @Override
    public void populateNonMain(StarSystemData data) {
        if (DEBUG) System.out.println(" Generating secondary ruins in " + data.system.getName());
        boolean special = data.isBlackHole() || data.isNebula() || data.isPulsar();
        if (special) {
            addResearchStations(data, 0.75f, 1, 1, createStringPicker(Entities.STATION_RESEARCH, 10f));
        }

        // Wayfarer: SECONDARY_SKIP_CHANCE (vanilla 0.5)
        if (random.nextFloat() < SECONDARY_SKIP_CHANCE) return;

        if (!data.resourceRich.isEmpty()) {
            addMiningStations(data, 0.5f, 1, 1, createStringPicker(Entities.STATION_MINING, 10f));
        }

        if (!special && !data.habitable.isEmpty()) {
            // ruins on planet, or orbital station
            addHabCenters(data, 0.25f, 1, 1, createStringPicker(Entities.ORBITAL_HABITAT, 10f));
        }

        WeightedRandomPicker<String> factions = SalvageSpecialAssigner.getNearbyFactions(random, data.system.getCenter(),
                15f, 10f, 10f);

        addShipGraveyard(data, 0.05f, 1, 1, factions);

        addDebrisFields(data, 0.25f, 1, 2);

        addDerelictShips(data, 0.5f, 0, 3, factions);

        addCaches(data, 0.25f, 0, 2, createStringPicker(
                Entities.WEAPONS_CACHE, 4f,
                Entities.WEAPONS_CACHE_SMALL, 10f,
                Entities.WEAPONS_CACHE_HIGH, 4f,
                Entities.WEAPONS_CACHE_SMALL_HIGH, 10f,
                Entities.WEAPONS_CACHE_LOW, 4f,
                Entities.WEAPONS_CACHE_SMALL_LOW, 10f,
                Entities.SUPPLY_CACHE, 4f,
                Entities.SUPPLY_CACHE_SMALL, 10f,
                Entities.EQUIPMENT_CACHE, 4f,
                Entities.EQUIPMENT_CACHE_SMALL, 10f
                ));

    }
}
