package wayfarer.patches.clusters;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.impl.campaign.intel.AnalyzeEntityMissionIntel;
import com.fs.starfarer.api.util.Misc;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.match.MethodType;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import wayfarer.procgen.clusters.ClusterDistance;

/** The reward grows with the target's distance from (0, 0); a target near a cluster pays like one near the core. */
@Patch(target = @ClassMatch(subtype = AnalyzeEntityMissionIntel.class))
public class ClusterAnalyzeRewardPatch {

    /** Also used for survey missions. */
    public static final float CLUSTER_DISTANCE_MULT = 1f;

    // The one call in the constructor: Misc.getDistance(new Vector2f(), entity.getLocationInHyperspace())
    @RedirectMethodCall(target = @MethodMatch(methodType = MethodType.CONSTRUCTOR),
            call = @MethodMatch(methodName = "getDistance", parameterTypes = {Vector2f.class, Vector2f.class}),
            owner = @ClassMatch(type = Misc.class))
    public static void redirectDistance(MethodCallContext context) {
        context.setResult(withClusters(context));
    }

    public static float withClusters(MethodCallContext context) {
        float coreDistance = (Float) context.call();
        Vector2f target = (Vector2f) context.getCallArg(1);
        return ClusterDistance.withClusters(coreDistance, target, CLUSTER_DISTANCE_MULT);
    }
}
