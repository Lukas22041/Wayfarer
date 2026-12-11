package wayfarer.patches.navigation;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.impl.campaign.fleets.RouteManager;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.RouteData;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import wayfarer.WayfarerUtils;
import wayfarer.navigation.RouteSpawnCheck;

/**
 * The route manager's spawn range check reads the route's position on the route Wayfarer places the fleet on, see
 * {@link RouteSpawnCheck}. Only this one call is redirected; everything else asking for a route's interpolated position
 * still gets vanilla's.
 */
@Patch(target = @ClassMatch(subtype = RouteManager.class))
public class RouteSpawnCheckPatch {

    @RedirectMethodCall(target = @MethodMatch(methodName = "shouldSpawn", parameterCount = 1),
            call = @MethodMatch(methodName = "getInterpolatedHyperLocation", parameterCount = 0),
            owner = @ClassMatch(subtype = RouteData.class))
    public static void redirectInterpolatedLocation(MethodCallContext context) {
        Vector2f vanilla = (Vector2f) context.call();
        RouteSpawnCheck check = WayfarerUtils.getTransientSectorData().getRouteSpawnCheck();
        context.setResult(check.getLocation((RouteData) context.getCallReceiver(), vanilla));
    }
}
