package wayfarer.patches.clusters;

import org.lwjgl.util.vector.Vector;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.impl.campaign.intel.bases.PirateBaseManager;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import wayfarer.procgen.clusters.ClusterDistance;

/** Pirate bases spawn within 36000 units of the core unless nothing qualifies there; systems near clusters count too. */
@Patch(target = @ClassMatch(subtype = PirateBaseManager.class))
public class ClusterPirateBasePatch {

    /** Also used for Luddic Path bases. */
    public static final float CLUSTER_DISTANCE_MULT = 2.5f;

    // The one length() call in the method: system.getLocation().length()
    @RedirectMethodCall(target = @MethodMatch(methodName = "pickSystemForPirateBase", parameterCount = 0),
            call = @MethodMatch(methodName = "length", parameterCount = 0),
            owner = @ClassMatch(subtype = Vector.class))
    public static void redirectDistance(MethodCallContext context) {
        context.setResult(withClusters(context));
    }

    public static float withClusters(MethodCallContext context) {
        float coreDistance = (Float) context.call();
        Vector2f loc = context.getInferredCallReceiver();
        return ClusterDistance.withClusters(coreDistance, loc, CLUSTER_DISTANCE_MULT);
    }
}
