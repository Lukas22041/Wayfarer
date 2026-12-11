package wayfarer;

import java.util.Map;
import java.util.WeakHashMap;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;

import wayfarer.navigation.FleetNavigation;
import wayfarer.navigation.RouteSpawnCheck;

/**
 * Per-sector data that isn't saved and starts empty after every load. Since it belongs to the sector, it may reference
 * anything in it.
 */
public class WayfarerTransientSectorData {

    private final Map<CampaignFleetAPI, FleetNavigation> fleetNavigation = new WeakHashMap<CampaignFleetAPI, FleetNavigation>();
    private RouteSpawnCheck routeSpawnCheck;

    public FleetNavigation getFleetNavigation(CampaignFleetAPI fleet) {
        return fleetNavigation.computeIfAbsent(fleet, key -> new FleetNavigation());
    }

    public RouteSpawnCheck getRouteSpawnCheck() {
        if (routeSpawnCheck == null) routeSpawnCheck = new RouteSpawnCheck();
        return routeSpawnCheck;
    }
}
