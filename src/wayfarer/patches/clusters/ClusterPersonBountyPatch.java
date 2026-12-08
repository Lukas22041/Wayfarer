package wayfarer.patches.clusters;

import org.lwjgl.util.vector.Vector;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.impl.campaign.intel.PersonBountyIntel;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import wayfarer.procgen.clusters.ClusterDistance;

/** Person bounty hideouts are weighted by distance from the core (zero at 25 LY); systems near clusters count too. */
@Patch(target = @ClassMatch(subtype = PersonBountyIntel.class))
public class ClusterPersonBountyPatch {

    public static final float CLUSTER_DISTANCE_MULT = 2f;

    // The one length() call in the method: system.getLocation().length()
    @RedirectMethodCall(target = @MethodMatch(methodName = "pickHideoutLocation", parameterCount = 0),
            call = @MethodMatch(methodName = "length", parameterCount = 0),
            owner = @ClassMatch(subtype = Vector.class))
    public static void redirectDistance(MethodCallContext context) {
        float coreDistance = (Float) context.call();
        Vector2f loc = context.getInferredCallReceiver();
        context.setResult(ClusterDistance.withClusters(coreDistance, loc, CLUSTER_DISTANCE_MULT));
    }
}
