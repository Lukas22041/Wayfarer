package wayfarer.procgen.themes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.ids.Entities;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.procgen.Constellation;
import com.fs.starfarer.api.impl.campaign.procgen.NameAssigner;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RemnantSeededFleetManager;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RemnantStationFleetManager;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RemnantThemeGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.SalvageSpecialAssigner;
import com.fs.starfarer.api.impl.campaign.procgen.themes.SalvageSpecialAssigner.SpecialCreationContext;
import com.fs.starfarer.api.impl.campaign.procgen.themes.ThemeGenContext;
import com.fs.starfarer.api.impl.campaign.procgen.themes.Themes;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/**
 * Vanilla's RemnantThemeGenerator with a narrower constellation range scaled by the sector size, constellations
 * picked in random order instead of closest to the center first, and fewer empty secondary systems.
 *
 * generateForSector and populateNonMain are copies of vanilla's (0.98.5a), changes are marked with "Wayfarer:".
 * Re-sync them with vanilla after game updates.
 */
public class WayfarerRemnantThemeGenerator extends RemnantThemeGenerator {

    // Wayfarer: replaces vanilla's MIN/MAX_CONSTELLATIONS_WITH_REMNANTS (15 to 25), before scaling
    public static final int MIN_CONSTELLATIONS = 18;
    public static final int MAX_CONSTELLATIONS = 23;

    // Wayfarer: chance that a secondary system gets nothing beyond the special-system research station (vanilla 0.5)
    public static final float SECONDARY_SKIP_CHANCE = 0.33f;

    protected final float scale;

    public WayfarerRemnantThemeGenerator(float scale) {
        this.scale = scale;
    }

    @Override
    public void generateForSector(ThemeGenContext context, float allowedUnusedFraction) {

        float total = (float) (context.constellations.size() - context.majorThemes.size()) * allowedUnusedFraction;
        if (total <= 0) return;

        // Wayfarer: range of 18 to 23 constellations (vanilla 15 to 25), scaled by the sector size
        int num = (int) StarSystemGenerator.getNormalRandom(MIN_CONSTELLATIONS * scale, MAX_CONSTELLATIONS * scale);
        if (num > total) num = (int) total;


        int numDestroyed = (int) (num * (0.23f + 0.1f * random.nextFloat()));
        if (numDestroyed < 1) numDestroyed = 1;
        int numSuppressed = (int) (num * (0.23f + 0.1f * random.nextFloat()));
        if (numSuppressed < 1) numSuppressed = 1;

        float suppressedStationMult = 0.5f;
        int suppressedStations = (int) Math.ceil(numSuppressed * suppressedStationMult);

        WeightedRandomPicker<Boolean> addSuppressedStation = new WeightedRandomPicker<Boolean>(random);
        for (int i = 0; i < numSuppressed; i++) {
            if (i < suppressedStations) {
                addSuppressedStation.add(true, 1f);
            } else {
                addSuppressedStation.add(false, 1f);
            }
        }

        List<Constellation> constellations = getSortedAvailableConstellations(context, false, new Vector2f(), null);
        // Wayfarer: random order instead of closest to the sector center first (vanilla: Collections.reverse(constellations))
        Collections.shuffle(constellations, random);

        float skipProb = CONSTELLATION_SKIP_PROB;
        if (total < num / (1f - skipProb)) {
            skipProb = 1f - (num / total);
        }

        List<StarSystemData> remnantSystems = new ArrayList<StarSystemData>();

        if (DEBUG) System.out.println("\n\n\n");
        if (DEBUG) System.out.println("Generating remnant systems");

        int count = 0;

        int numUsed = 0;
        for (int i = 0; i < num && i < constellations.size(); i++) {
            Constellation c = constellations.get(i);
            if (random.nextFloat() < skipProb) {
                if (DEBUG) System.out.println("Skipping constellation " + c.getName());
                skipProb -= 0.05f;
                continue;
            }


            List<StarSystemData> systems = new ArrayList<StarSystemData>();
            for (StarSystemAPI system : c.getSystems()) {
                StarSystemData data = computeSystemData(system);
                systems.add(data);
            }

            List<StarSystemData> mainCandidates = getSortedSystemsSuitedToBePopulated(systems);

            int numMain = 1 + random.nextInt(2);
            if (numMain > mainCandidates.size()) numMain = mainCandidates.size();
            if (numMain <= 0) {
                if (DEBUG) System.out.println("Skipping constellation " + c.getName() + ", no suitable main candidates");
                continue;
            }

            RemnantSystemType type = RemnantSystemType.RESURGENT;
            if (numUsed < numDestroyed) {
                type = RemnantSystemType.DESTROYED;
            } else if (numUsed < numDestroyed + numSuppressed) {
                type = RemnantSystemType.SUPPRESSED;
            }

            context.majorThemes.put(c, Themes.REMNANTS);
            numUsed++;

            if (DEBUG) System.out.println("Generating " + numMain + " main systems in " + c.getName());
            for (int j = 0; j < numMain; j++) {
                StarSystemData data = mainCandidates.get(j);
                populateMain(data, type);

                data.system.addTag(Tags.THEME_INTERESTING);
                data.system.addTag(Tags.THEME_REMNANT);
                if (type != RemnantSystemType.DESTROYED) {
                    data.system.addTag(Tags.THEME_UNSAFE);
                }
                data.system.addTag(Tags.THEME_REMNANT_MAIN);
                data.system.addTag(type.getTag());
                remnantSystems.add(data);

                if (!NameAssigner.isNameSpecial(data.system)) {
                    NameAssigner.assignSpecialNames(data.system);
                }


                if (type == RemnantSystemType.DESTROYED) {
                    RemnantSeededFleetManager fleets = new RemnantSeededFleetManager(data.system, 3, 8, 1, 2, 0.05f);
                    data.system.addScript(fleets);
                } else if (type == RemnantSystemType.SUPPRESSED) {
                    RemnantSeededFleetManager fleets = new RemnantSeededFleetManager(data.system, 7, 12, 4, 12, 0.25f);
                    data.system.addScript(fleets);

                    Boolean addStation = random.nextFloat() < suppressedStationMult;
                    if (j == 0 && !addSuppressedStation.isEmpty()) addSuppressedStation.pickAndRemove();
                    if (addStation) {
                        List<CampaignFleetAPI> stations = addBattlestations(data, 1f, 1, 1, createStringPicker("remnant_station2_Damaged", 10f));
                        for (CampaignFleetAPI station : stations) {
                            int maxFleets = 2 + random.nextInt(3);
                            RemnantStationFleetManager activeFleets = new RemnantStationFleetManager(
                                    station, 1f, 0, maxFleets, 25f, 6, 12);
                            data.system.addScript(activeFleets);
                        }

                    }
                } else if (type == RemnantSystemType.RESURGENT) {
                    List<CampaignFleetAPI> stations = addBattlestations(data, 1f, 1, 1, createStringPicker("remnant_station2_Standard", 10f));
                    for (CampaignFleetAPI station : stations) {
                        int maxFleets = 8 + random.nextInt(5);
                        RemnantStationFleetManager activeFleets = new RemnantStationFleetManager(
                                station, 1f, 0, maxFleets, 15f, 8, 24);
                        data.system.addScript(activeFleets);
                    }
                }
            }

            for (StarSystemData data : systems) {
                int index = mainCandidates.indexOf(data);
                if (index >= 0 && index < numMain) continue;

                populateNonMain(data);

                if (type == RemnantSystemType.DESTROYED) {
                    data.system.addTag(Tags.THEME_INTERESTING_MINOR);
                } else {
                    data.system.addTag(Tags.THEME_INTERESTING);
                }
                data.system.addTag(Tags.THEME_REMNANT);
                data.system.addTag(Tags.THEME_REMNANT_SECONDARY);
                data.system.addTag(type.getTag());
                remnantSystems.add(data);

                if (random.nextFloat() < 0.5f) {
                    RemnantSeededFleetManager fleets = new RemnantSeededFleetManager(data.system, 1, 3, 1, 2, 0.05f);
                    data.system.addScript(fleets);
                } else {
                    data.system.addTag(Tags.THEME_REMNANT_NO_FLEETS);
                }
            }

            count++;
        }

        SpecialCreationContext specialContext = new SpecialCreationContext();
        specialContext.themeId = getThemeId();
        SalvageSpecialAssigner.assignSpecials(remnantSystems, specialContext);

        addDefenders(remnantSystems);

        if (DEBUG) System.out.println("Finished generating remnant systems\n\n\n\n\n");

    }

    @Override
    public void populateNonMain(StarSystemData data) {
        if (DEBUG) System.out.println(" Generating secondary remnant system in " + data.system.getName());
        boolean special = data.isBlackHole() || data.isNebula() || data.isPulsar();
        if (special) {
            addResearchStations(data, 0.75f, 1, 1, createStringPicker(Entities.STATION_RESEARCH_REMNANT, 10f));
        }

        // Wayfarer: SECONDARY_SKIP_CHANCE (vanilla 0.5)
        if (random.nextFloat() < SECONDARY_SKIP_CHANCE) return;

        if (!data.resourceRich.isEmpty()) {
            addMiningStations(data, 0.5f, 1, 1, createStringPicker(Entities.STATION_MINING_REMNANT, 10f));
        }

        if (!special && !data.habitable.isEmpty()) {
            // ruins on planet, or orbital station
            addHabCenters(data, 0.25f, 1, 1, createStringPicker(Entities.ORBITAL_HABITAT_REMNANT, 10f));
        }


        addShipGraveyard(data, 0.05f, 1, 1,
                createStringPicker(Factions.TRITACHYON, 10f, Factions.HEGEMONY, 7f, Factions.INDEPENDENT, 3f));

        addDebrisFields(data, 0.25f, 1, 2);

        addDerelictShips(data, 0.5f, 0, 3,
                createStringPicker(Factions.TRITACHYON, 10f, Factions.HEGEMONY, 7f, Factions.INDEPENDENT, 3f));

        addCaches(data, 0.25f, 0, 2, createStringPicker(
                Entities.WEAPONS_CACHE_REMNANT, 4f,
                Entities.WEAPONS_CACHE_SMALL_REMNANT, 10f,
                Entities.SUPPLY_CACHE, 4f,
                Entities.SUPPLY_CACHE_SMALL, 10f,
                Entities.EQUIPMENT_CACHE, 4f,
                Entities.EQUIPMENT_CACHE_SMALL, 10f
                ));

    }
}
