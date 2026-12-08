/*
 * Based on RandomCoreThemePsuedoGenerator and ExerelinProcGen.spawnCommRelays from Nexerelin by Histidine
 * (https://github.com/Histidine91/Nexerelin), used with permission. Changes for Wayfarer are marked with "Wayfarer:"
 * comments.
 * See LICENSE.txt for Nexerelin's MIT license notice.
 */
package wayfarer.procgen.clusters;

import java.util.ArrayList;
import java.util.List;

import org.apache.log4j.Logger;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.ids.Entities;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.procgen.Constellation;
import com.fs.starfarer.api.impl.campaign.procgen.themes.BaseThemeGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.MiscellaneousThemeGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.SalvageSpecialAssigner;
import com.fs.starfarer.api.impl.campaign.procgen.themes.ThemeGenContext;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/** Not a registered theme: only used for BaseThemeGenerator's helpers and the miscellaneous theme's objects. */
public class ClusterThemeHelper extends BaseThemeGenerator {

    public static final float PROB_TO_ADD_SOMETHING = 0.6f;

    private static final Logger log = Global.getLogger(ClusterThemeHelper.class);

    @Override
    public int getOrder() {
        return 2500;
    }

    @Override
    public String getThemeId() {
        return "wayfarer_cluster";
    }

    @Override
    public void generateForSector(ThemeGenContext context, float allowedUnusedFraction) {
        for (Constellation c : context.constellations) {
            populate(c);
        }
    }

    public void populate(Constellation c) {
        List<StarSystemData> systems = new ArrayList<StarSystemData>();
        for (StarSystemAPI system : c.getSystems()) {
            systems.add(computeSystemData(system));
        }

        for (StarSystemData data : systems) {
            if (random.nextFloat() > PROB_TO_ADD_SOMETHING) continue;
            // Wayfarer: sometimes debris around the gate (Nexerelin: never). No graveyard, the factions aren't placed yet
            addInactiveGate(data, 0.7f, GATE_DEBRIS_CHANCE, 0, new WeightedRandomPicker<String>(random));
            addObjectives(data, 0.75f);
        }
    }

    public static final float GATE_DEBRIS_CHANCE = 0.25f;

    /**
     * Wayfarer: wrecks, debris fields, caches and research stations from vanilla's miscellaneous theme
     * ({@link MiscellaneousThemeGenerator#populateNonMain}, which skips half the systems itself), plus their salvage
     * specials. Run after the markets exist, so wrecks belong to nearby factions.
     */
    public void addMiscThemeObjects(List<StarSystemAPI> systems) {
        MiscellaneousThemeGenerator misc = new MiscellaneousThemeGenerator();
        List<StarSystemData> all = new ArrayList<StarSystemData>();
        for (StarSystemAPI system : systems) {
            StarSystemData data = computeSystemData(system);
            misc.populateNonMain(data);
            all.add(data);
        }
        SalvageSpecialAssigner.SpecialCreationContext specialContext = new SalvageSpecialAssigner.SpecialCreationContext();
        specialContext.themeId = misc.getThemeId();
        SalvageSpecialAssigner.assignSpecials(all, specialContext);
    }

    /**
     * Turns on the system's objectives for the capital's faction and makes sure it has a working comm relay.
     * Wayfarer: Nexerelin only adds a relay when the system has no stable location; here a stable location is used
     * for it, so every populated cluster system can receive queued intel.
     */
    public void activateObjectives(StarSystemAPI system, String factionId) {
        SectorEntityToken relay = null;
        for (SectorEntityToken objective : system.getEntitiesWithTag(Tags.OBJECTIVE)) {
            objective.getMemoryWithoutUpdate().unset(MemFlags.OBJECTIVE_NON_FUNCTIONAL);
            // Wayfarer: every objective goes to the capital's faction, not just the relay
            objective.setFaction(factionId);
            if (objective.hasTag(Tags.COMM_RELAY)) relay = objective;
        }
        if (relay != null) return;

        List<SectorEntityToken> stableLocations = system.getEntitiesWithTag(Tags.STABLE_LOCATION);
        if (!stableLocations.isEmpty()) {
            SectorEntityToken loc = stableLocations.get(0);
            relay = system.addCustomEntity(null, null, Entities.COMM_RELAY, factionId);
            if (loc.getOrbit() != null) relay.setOrbit(loc.getOrbit().makeCopy());
            relay.setLocation(loc.getLocation().x, loc.getLocation().y);
            system.removeEntity(loc);
            return;
        }

        AddedEntity added = addCommRelay(computeSystemData(system), 1f);
        if (added == null || added.entity == null) {
            log.warn("Wayfarer: found no spot for a comm relay in cluster system " + system.getName());
            return;
        }
        added.entity.getMemoryWithoutUpdate().unset(MemFlags.OBJECTIVE_NON_FUNCTIONAL);
        added.entity.setFaction(factionId);
    }
}
