package wayfarer.patches.navigation;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.ai.NavigationModulePlugin;
import com.fs.starfarer.campaign.ai.NavigationModule;

import patchlib.api.context.BeforeContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Before;
import patchlib.api.patch.Patch;
import patchlib.api.query.FieldQuery;
import patchlib.api.spec.FieldQuerySpec;
import wayfarer.navigation.FleetNavigation;

/**
 * Hands travelling NPC fleets in hyperspace a steering point from {@link FleetNavigation} instead of their destination.
 * Vanilla's tactical module passes the plain travel destination here every frame the fleet has no target; the
 * navigation module then steers towards it and adds its avoidance on top, which keeps working unchanged.
 *
 * Matches every navigation module, including ones other mods supply instead of vanilla's.
 */
@Patch(target = @ClassMatch(subtype = NavigationModulePlugin.class))
public class FleetNavigationPatch {

    private static final String DATA_KEY = "wayfarer_fleetNavigation";
    /** Vanilla's NavigationModule keeps it in its field "fleet". */
    private static final FieldQuerySpec FLEET = FieldQuery.create().subtype(CampaignFleetAPI.class).build();

    @Before(target = @MethodMatch(methodName = "setDestination", parameterCount = 1))
    public static void beforeSetDestination(BeforeContext context) {
        if (!context.isMostDerivedCall()) return;
        if (!(context.getArg(0) instanceof Vector2f destination)) return;

        // Vanilla's module must have the field, a missing one means the game changed. Other mods' modules may not.
        if (!(context.getSelf() instanceof NavigationModule) && !context.hasField(FLEET)) return;
        CampaignFleetAPI fleet = context.<CampaignFleetAPI>getField(FLEET).get();
        if (fleet == null) return;
        FleetNavigation navigation = context.getData().get(DATA_KEY);
        if (navigation == null) {
            navigation = new FleetNavigation();
            context.getData().put(DATA_KEY, navigation);
        }
        Vector2f steeringPoint = navigation.getSteeringPoint(fleet, destination);
        if (steeringPoint != null) context.setArg(0, steeringPoint);
    }
}
