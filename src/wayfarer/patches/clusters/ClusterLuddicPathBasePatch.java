package wayfarer.patches.clusters;

import org.lwjgl.util.vector.Vector;

import com.fs.starfarer.api.impl.campaign.intel.bases.LuddicPathBaseManager;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;

/** Same as {@link ClusterPirateBasePatch}, for Luddic Path bases. */
@Patch(target = @ClassMatch(subtype = LuddicPathBaseManager.class))
public class ClusterLuddicPathBasePatch {

    @RedirectMethodCall(target = @MethodMatch(methodName = "pickSystemForLPBase", parameterCount = 0),
            call = @MethodMatch(methodName = "length", parameterCount = 0),
            owner = @ClassMatch(subtype = Vector.class))
    public static void redirectDistance(MethodCallContext context) {
        context.setResult(ClusterPirateBasePatch.withClusters(context));
    }
}
