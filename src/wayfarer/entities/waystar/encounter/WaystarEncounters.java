package wayfarer.entities.waystar.encounter;

import java.util.Random;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.listeners.ListenerManagerAPI;
import com.fs.starfarer.api.impl.campaign.enc.EncounterManager;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;

import wayfarer.entities.waystar.WaystarTerrainPlugin;

/**
 * Fleets camping waystars, through vanilla's EncounterManager: {@link WaystarEncounterPoints} adds a point per waystar,
 * and the creators are copies of vanilla's slipstream ones that only pick those points.
 */
public final class WaystarEncounters {

    public static final String EP_TYPE = "wayfarer_ep_type_waystar";

    /** Chance a camping fleet orbits the waystar with ORBIT_AGGRESSIVE instead of circling it with DEFEND_LOCATION. */
    public static final float ORBIT_CHANCE = 0.5f;

    /**
     * How far DEFEND_LOCATION circles around the waystar's center, rolled once per fleet. The fleet AI adds the fleet's
     * radius and a random 0 to min(distance / 2, 200) every 3 to 6 days.
     */
    public static final float PATROL_DISTANCE = 250;
    public static final float PATROL_DISTANCE_RANDOM = 150f;

    private WaystarEncounters() {
    }

    public static void addCreators() {
        EncounterManager.CREATORS.add(new WaystarPirateEPEC());
        EncounterManager.CREATORS.add(new WaystarLuddicPathEPEC());
        EncounterManager.CREATORS.add(new WaystarMercenaryEPEC());
        EncounterManager.CREATORS.add(new WaystarScavengerEPEC());
        EncounterManager.CREATORS.add(new WaystarNoEPEC());
    }

    /** Also fully charges the fleet, as if it had been camping for a while, so it isn't seen charging up after spawning. */
    public static void addCampAssignment(CampaignFleetAPI fleet, SectorEntityToken waystar, float days, String text, Random random) {
        WaystarTerrainPlugin.setEfficiency(fleet, WaystarTerrainPlugin.getMaxEfficiency());
        if (random.nextFloat() < ORBIT_CHANCE) {
            fleet.addAssignment(FleetAssignment.ORBIT_AGGRESSIVE, waystar, days, text);
            return;
        }
        fleet.addAssignment(FleetAssignment.DEFEND_LOCATION, waystar, days, text);
        float distance = PATROL_DISTANCE + PATROL_DISTANCE_RANDOM * random.nextFloat();
        fleet.getMemoryWithoutUpdate().set(MemFlags.FLEET_PATROL_DISTANCE, distance);
    }

    public static void addPointProvider() {
        ListenerManagerAPI listeners = Global.getSector().getListenerManager();
        if (listeners.hasListenerOfClass(WaystarEncounterPoints.class)) return;
        listeners.addListener(new WaystarEncounterPoints(), true);
    }
}
