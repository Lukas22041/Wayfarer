package wayfarer.patches.navigation;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.impl.campaign.fleets.RouteLocationCalculator;

import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;
import wayfarer.navigation.RouteSpawnPlacement;

/**
 * Moves fleets that vanilla places on a straight line through hyperspace onto the route they would take, see
 * {@link RouteSpawnPlacement}. setLocation(fleet, progress, from, to) is where route fleets, patrols and fleet groups
 * get their spawn position; the overload with intervals ends up here as well.
 */
@Patch(target = @ClassMatch(type = RouteLocationCalculator.class))
public class RouteSpawnPlacementPatch {

    @After(target = @MethodMatch(methodName = "setLocation", parameterCount = 4))
    public static void afterSetLocation(AfterContext context) {
        if (!(context.getArg(0) instanceof CampaignFleetAPI fleet)) return;
        RouteSpawnPlacement.place(fleet, (SectorEntityToken) context.getArg(2), (SectorEntityToken) context.getArg(3));
    }
}
