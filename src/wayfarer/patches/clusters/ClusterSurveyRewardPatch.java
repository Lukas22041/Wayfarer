package wayfarer.patches.clusters;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.impl.campaign.intel.SurveyPlanetMissionIntel;
import com.fs.starfarer.api.util.Misc;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.match.MethodType;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;

/** Same as {@link ClusterAnalyzeRewardPatch}, for survey missions. */
@Patch(target = @ClassMatch(subtype = SurveyPlanetMissionIntel.class))
public class ClusterSurveyRewardPatch {

    @RedirectMethodCall(target = @MethodMatch(methodType = MethodType.CONSTRUCTOR),
            call = @MethodMatch(methodName = "getDistance", parameterTypes = {Vector2f.class, Vector2f.class}),
            owner = @ClassMatch(type = Misc.class))
    public static void redirectDistance(MethodCallContext context) {
        context.setResult(ClusterAnalyzeRewardPatch.withClusters(context));
    }
}
