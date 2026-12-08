package wayfarer.procgen.themes;

import java.util.ArrayList;
import java.util.List;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Entities;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.procgen.Constellation;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.DerelictThemeGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.ThemeGenContext;
import com.fs.starfarer.api.impl.campaign.procgen.themes.Themes;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.special.DomainSurveyDerelictSpecial.SpecialType;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/**
 * Vanilla's DerelictThemeGenerator with the number of mothership chains and cryosleepers scaled by the sector size,
 * and motherships picked from all constellations weighted by distance instead of only the farthest third.
 *
 * generateForSector and addMothershipChain are copies of vanilla's (0.98.5a), changes are marked with "Wayfarer:".
 * Re-sync them with vanilla after game updates.
 */
public class WayfarerDerelictThemeGenerator extends DerelictThemeGenerator {

    protected final float scale;

    public WayfarerDerelictThemeGenerator(float scale) {
        this.scale = scale;
    }

    @Override
    public void generateForSector(ThemeGenContext context, float allowedUnusedFraction) {

        float total = (float) (context.constellations.size() - context.majorThemes.size()) * allowedUnusedFraction;
        if (total <= 0) return;

        float avg1 = (BRANCHES_PER_MOTHERSHIP_MIN + BRANCHES_PER_MOTHERSHIP_MAX) / 2f;
        float avg2 = (BRANCHES_PER_SHIP_MIN + BRANCHES_PER_SHIP_MAX) / 2f;
        float perChain = 1 + avg1 + (avg1 * avg2);

        // Wayfarer: run vanilla's calculation (1 to 3 chains) on the vanilla-sized share of the sector,
        // then scale the result, so the chain count grows with the sector instead of hitting the cap of 3.
        float num = (total / scale) / perChain;
        if (num < 1) num = 1;
        if (num > 3) num = 3;

        if (num > 1 && num < 2) {
            num = 2;
        } else {
            num = Math.round(num);
        }
        num = Math.round(num * scale);

        List<AddedEntity> mothershipsSoFar = new ArrayList<AddedEntity>();

        for (int i = 0; i < num; i++) {
            addMothershipChain(context, mothershipsSoFar);
        }



        WeightedRandomPicker<StarSystemAPI> cryoSystems = new WeightedRandomPicker<StarSystemAPI>(StarSystemGenerator.random);
        WeightedRandomPicker<StarSystemAPI> backup = new WeightedRandomPicker<StarSystemAPI>(StarSystemGenerator.random);
        OUTER: for (StarSystemAPI system : Global.getSector().getStarSystems()) {
            float w = 0f;
            if (system.hasTag(Tags.THEME_DERELICT_PROBES)) {
                w = 10f;
            } else if (system.hasTag(Tags.THEME_DERELICT_SURVEY_SHIP)) {
                w = 10f;
            } else if (system.hasTag(Tags.THEME_DERELICT_MOTHERSHIP)) {
                w = 10f;
            } else if (system.hasTag(Tags.THEME_DERELICT)) {
                w = 10f;
            } else {
                continue;
            }

            int numPlanets = 0;
            boolean hasHab = false;
            for (PlanetAPI planet : system.getPlanets()) {
                if (planet.isStar()) continue;
                if (planet.getSpec().isPulsar()) continue OUTER;
                hasHab |= planet.getMarket() != null && planet.getMarket().hasCondition(Conditions.HABITABLE);
                numPlanets++;
            }

            WeightedRandomPicker<StarSystemAPI> use = cryoSystems;
            if (!hasHab || numPlanets < 3) {
                use = backup;
            }

            if (hasHab) w += 5;
            w += numPlanets;

            if (use == backup) {
                w *= 0.0001f;
            }
            use.add(system, w);
        }

        // Wayfarer: scaled the vanilla count of 2
        int numCryo = Math.round(2 * scale);
        if (cryoSystems.isEmpty() || cryoSystems.getItems().size() < numCryo + 1) {
            cryoSystems.addAll(backup);
        }

        int added = 0;
        WeightedRandomPicker<String> cryosleeperNames = new WeightedRandomPicker<String>(random);
        cryosleeperNames.add("Calypso");
        cryosleeperNames.add("Tantalus");
        while (added < numCryo && !cryoSystems.isEmpty()) {
            StarSystemAPI pick = cryoSystems.pickAndRemove();
            String name = cryosleeperNames.pickAndRemove(); // Wayfarer: null once the names run out, giving an unnamed cryosleeper
            AddedEntity cryo = addCryosleeper(pick, name);
            if (cryo != null) {
                added++;
            }
        }
    }

    @Override
    protected void addMothershipChain(ThemeGenContext context, List<AddedEntity> mothershipsSoFar) {

        List<AddedEntity> all = new ArrayList<AddedEntity>();


        Vector2f center = new Vector2f();
        for (AddedEntity e : mothershipsSoFar) {
            Vector2f.add(center, e.entity.getLocationInHyperspace(), center);
        }
        center.scale(1f / (float)(mothershipsSoFar.size() + 1f));

        List<Constellation> constellations = getSortedAvailableConstellations(context, false, center, null);
        WeightedRandomPicker<Constellation> picker = new WeightedRandomPicker<Constellation>(StarSystemGenerator.random);
        // Wayfarer: every available constellation is a candidate, weighted by its distance from the center, so
        // motherships still lean outwards but can also land mid-sector (vanilla: only the farthest third, unweighted)
        for (Constellation c : constellations) {
            picker.add(c, Misc.getDistance(c.getLocation(), center));
        }

        Constellation main = picker.pick();
        if (main == null) return;

        if (DEBUG) {
            System.out.println("Picked for mothership chain start: [" + main.getNameWithType() + "] (" + (int)main.getLocation().x + ", " + (int)main.getLocation().y + ")");
        }

        constellations.remove(main);
        context.majorThemes.put(main, Themes.DERELICTS);


        StarSystemAPI mainSystem = main.getSystemWithMostPlanets();
        if (mainSystem == null) return;

        for (StarSystemAPI system : main.getSystems()) {
            system.addTag(Tags.THEME_DERELICT);
        }

        AddedEntity mothership = addMothership(mainSystem);
        if (mothership == null) return;

        all.add(mothership);

        if (DEBUG) {
            System.out.println("  Added mothership to [" + mainSystem.getNameWithLowercaseType() + "]");
        }

        // probes in mothership system
        int probesNearMothership = getNumProbesForSystem(mothership.entity.getContainingLocation());
        List<AddedEntity> added = addToSystem(mainSystem, Entities.DERELICT_SURVEY_PROBE, probesNearMothership);
        all.addAll(added);


        linkFractionToParent(mothership, added,
                BASE_LINK_FRACTION,
                SpecialType.LOCATION_MOTHERSHIP);

        // survey ships in mothership constellation
        int surveyShipsNearMothership = (int) Math.round(StarSystemGenerator.getRandom(0, 3));
        if (surveyShipsNearMothership > main.getSystems().size()) surveyShipsNearMothership = main.getSystems().size();
        if (DEBUG) {
            System.out.println(String.format("Adding %d survey ships near mothership", surveyShipsNearMothership));
        }
        List<AddedEntity> addedShips = addToConstellation(main, Entities.DERELICT_SURVEY_SHIP, surveyShipsNearMothership, false);
        all.addAll(addedShips);

        // probes in each system with survey ship
        for (AddedEntity e : addedShips) {
            int probesNearSurveyShip = (int) Math.round(StarSystemGenerator.getRandom(1, 3));
            added = addProbes((StarSystemAPI) e.entity.getContainingLocation(), probesNearSurveyShip);
            all.addAll(added);

            linkFractionToParent(e, added,
                    BASE_LINK_FRACTION,
                    SpecialType.LOCATION_SURVEY_SHIP);
        }

        linkFractionToParent(mothership, addedShips,
                BASE_LINK_FRACTION,
                SpecialType.LOCATION_MOTHERSHIP);

        constellations = getSortedAvailableConstellations(context, false, mothership.entity.getLocationInHyperspace(), null);
        picker = new WeightedRandomPicker<Constellation>(StarSystemGenerator.random);
        for (int i = constellations.size() - 7; i < constellations.size(); i++) {
            if (i < 0) continue;
            picker.add(constellations.get(i));
        }

        int numSurveyShipsInNearConstellations = (int) Math.round(StarSystemGenerator.getRandom(BRANCHES_PER_MOTHERSHIP_MIN, BRANCHES_PER_MOTHERSHIP_MAX));
        if (DEBUG) {
            System.out.println(String.format("Adding up to %d survey ships", numSurveyShipsInNearConstellations));
        }
        List<Constellation> constellationsForSurveyShips = new ArrayList<Constellation>();
        for (int i = 0; i < numSurveyShipsInNearConstellations && !picker.isEmpty(); i++) {
            constellationsForSurveyShips.add(picker.pickAndRemove());
        }
        List<AddedEntity> outerShips = new ArrayList<AddedEntity>();


        for (Constellation c : constellationsForSurveyShips) {
            context.majorThemes.put(c, Themes.DERELICTS);

            if (DEBUG) {
                System.out.println("  Picked for survey ship: [" + c.getNameWithType() + "]");
            }

            addedShips = addToConstellation(c, Entities.DERELICT_SURVEY_SHIP, 1, true);
            if (addedShips.isEmpty()) continue;

            all.addAll(addedShips);

            AddedEntity ship = addedShips.get(0);
            outerShips.addAll(addedShips);

            int probesNearSurveyShip = getNumProbesForSystem(ship.entity.getContainingLocation());
            added = addProbes((StarSystemAPI) ship.entity.getContainingLocation(), probesNearSurveyShip);
            all.addAll(added);

            linkFractionToParent(ship, added,
                    BASE_LINK_FRACTION,
                    SpecialType.LOCATION_SURVEY_SHIP);

            int probesInSameConstellation = (int) Math.round(StarSystemGenerator.getRandom(2, 5));
            int max = c.getSystems().size() + 2;
            if (probesInSameConstellation > max) probesInSameConstellation = max;

            added = addToConstellation(c, Entities.DERELICT_SURVEY_PROBE, probesInSameConstellation, false);
            all.addAll(added);

            linkFractionToParent(ship, added,
                    BASE_LINK_FRACTION,
                    SpecialType.LOCATION_SURVEY_SHIP);


            List<Constellation> c2 = getSortedAvailableConstellations(context, false, c.getLocation(), constellationsForSurveyShips);
            WeightedRandomPicker<Constellation> p2 = new WeightedRandomPicker<Constellation>(StarSystemGenerator.random);
            for (int i = c2.size() - 3; i < c2.size(); i++) {
                if (i < 0) continue;
                p2.add(constellations.get(i));
            }

            int probeSystemsNearShip = (int) Math.round(StarSystemGenerator.getRandom(BRANCHES_PER_SHIP_MIN, BRANCHES_PER_SHIP_MAX));
            int k = 0;
            if (DEBUG) {
                System.out.println(String.format("Adding probes to %d constellations near survey ship", probeSystemsNearShip));
            }
            List<AddedEntity> probes3 = new ArrayList<AddedEntity>();
            while (k < probeSystemsNearShip && !p2.isEmpty()) {
                Constellation pick = p2.pickAndRemove();
                k++;
                context.majorThemes.put(pick, Themes.NO_THEME);
                int probesInConstellation = (int) Math.round(StarSystemGenerator.getRandom(1, 3));
                probes3.addAll(addToConstellation(pick, Entities.DERELICT_SURVEY_PROBE, probesInConstellation, false));
            }

            all.addAll(probes3);
            linkFractionToParent(ship, probes3,
                    BASE_LINK_FRACTION,
                    SpecialType.LOCATION_MOTHERSHIP);
        }

        linkFractionToParent(mothership, outerShips,
                BASE_LINK_FRACTION,
                SpecialType.LOCATION_MOTHERSHIP);


        assignRandomSpecials(all);
    }
}
