package wayfarer.procgen.themes;

import java.util.ArrayList;
import java.util.List;

import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.ids.Entities;
import com.fs.starfarer.api.impl.campaign.ids.StarTypes;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.procgen.Constellation;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator.StarSystemType;
import com.fs.starfarer.api.impl.campaign.procgen.themes.MiscellaneousThemeGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.SalvageSpecialAssigner;
import com.fs.starfarer.api.impl.campaign.procgen.themes.ThemeGenContext;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/**
 * Vanilla's MiscellaneousThemeGenerator with the number of gates and coronal taps scaled by the sector size, and
 * fewer empty systems.
 *
 * Gates and PROB_TO_ADD_SOMETHING: vanilla keeps them in public static fields, which are changed for the duration of
 * generateForSector and then restored.
 * Coronal taps and system contents: addCoronalTaps and populateNonMain are copies of vanilla's (0.98.5a), changes are
 * marked with "Wayfarer:". Re-sync them with vanilla after game updates.
 */
public class WayfarerMiscellaneousThemeGenerator extends MiscellaneousThemeGenerator {

    // Wayfarer: replaces PROB_TO_ADD_SOMETHING, the chance that an unthemed system gets populated at all (vanilla 0.5)
    public static final float PROB_TO_POPULATE = 1f;

    // Wayfarer: chance that a populated system gets nothing beyond the special-system research station (vanilla 0.5)
    public static final float SKIP_CHANCE = 0.33f;

    protected final float scale;

    public WayfarerMiscellaneousThemeGenerator(float scale) {
        this.scale = scale;
    }

    @Override
    public void generateForSector(ThemeGenContext context, float allowedUnusedFraction) {
        int minGates = MIN_GATES;
        int maxGates = MAX_GATES;
        int minGatesToAdd = MIN_GATES_TO_ADD;
        float probToAddSomething = PROB_TO_ADD_SOMETHING;
        try {
            // Wayfarer: PROB_TO_POPULATE (vanilla PROB_TO_ADD_SOMETHING = 0.5)
            PROB_TO_ADD_SOMETHING = PROB_TO_POPULATE;
            MIN_GATES = Math.round(minGates * scale);
            MAX_GATES = Math.round(maxGates * scale);
            MIN_GATES_TO_ADD = Math.round(minGatesToAdd * scale);
            super.generateForSector(context, allowedUnusedFraction);
        } finally {
            MIN_GATES = minGates;
            MAX_GATES = maxGates;
            MIN_GATES_TO_ADD = minGatesToAdd;
            PROB_TO_ADD_SOMETHING = probToAddSomething;
        }
    }

    @Override
    public void populateNonMain(StarSystemData data) {
        if (DEBUG) System.out.println(" Generating misc derelicts in system " + data.system.getName());
        boolean special = data.isBlackHole() || data.isNebula() || data.isPulsar();
        if (special) {
            addResearchStations(data, 0.25f, 1, 1, createStringPicker(Entities.STATION_RESEARCH, 10f));
        }

        // Wayfarer: SKIP_CHANCE (vanilla 0.5)
        if (random.nextFloat() < SKIP_CHANCE) return;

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

    @Override
    protected void addCoronalTaps(ThemeGenContext context) {
        if (DEBUG) System.out.println("Adding coronal taps...");

        List<Constellation> list = new ArrayList<Constellation>(context.constellations);

        WeightedRandomPicker<StarSystemAPI> tapSystems = new WeightedRandomPicker<StarSystemAPI>(StarSystemGenerator.random);
        WeightedRandomPicker<StarSystemAPI> backup = new WeightedRandomPicker<StarSystemAPI>(StarSystemGenerator.random);
        for (Constellation c : list) {
            for (StarSystemAPI system : c.getSystems()) {
                if (system.hasTag(Tags.THEME_SPECIAL)) continue;

                float w = 0f;
                if (system.hasTag(Tags.THEME_REMNANT)) {
                    w = 10f;
                } else if (system.hasTag(Tags.THEME_DERELICT)) {
                    w = 10f;
                } else if (system.hasTag(Tags.THEME_RUINS)) {
                    w = 10f;
                } else if (system.hasTag(Tags.THEME_MISC)) {
                    w = 5f;
                }

                if (w <= 0) continue;

                if (system.getType() == StarSystemType.TRINARY_2CLOSE) {
                    w *= 5f;
                }

                boolean hasBlueStar = false;
                boolean hasNormalStar = false;
                for (PlanetAPI planet : system.getPlanets()) {
                    if (!planet.isNormalStar()) continue;
                    if (planet.getTypeId().equals(StarTypes.BLUE_GIANT) ||
                            planet.getTypeId().equals(StarTypes.BLUE_SUPERGIANT)) {
                        hasBlueStar = true;
                    }
                    hasNormalStar = true;
                }

                if (!hasNormalStar) continue;

                WeightedRandomPicker<StarSystemAPI> use = tapSystems;
                if (!hasBlueStar) {
                    use = backup;
                }
                use.add(system, w);
            }
        }

        // Wayfarer: scaled the vanilla count of 2
        int numTaps = Math.round(2 * scale);
        int added = 0;
        while (added < numTaps && (!tapSystems.isEmpty() || !backup.isEmpty())) {
            StarSystemAPI pick = tapSystems.pickAndRemove();
            if (pick == null) {
                pick = backup.pickAndRemove();
            }
            if (pick == null) break;
            AddedEntity tap = addCoronalTap(pick);
            if (tap != null) {
                added++;
            }
        }

        if (DEBUG) System.out.println("Done adding coronal taps\n\n\n");
    }
}
