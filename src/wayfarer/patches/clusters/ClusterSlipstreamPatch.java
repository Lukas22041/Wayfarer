package wayfarer.patches.clusters;

import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.velfield.SlipstreamManager;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import wayfarer.procgen.clusters.ClusterGenerator;

/** Core worlds block slipstreams within 4000 units of each system; cluster systems (tagged as core) don't. */
@Patch(target = @ClassMatch(subtype = SlipstreamManager.class))
public class ClusterSlipstreamPatch {

    @RedirectMethodCall(target = @MethodMatch(methodName = "updateGrid", parameterCount = 0),
            call = @MethodMatch(methodName = "hasTag", parameterCount = 1),
            owner = @ClassMatch(subtype = LocationAPI.class))
    public static void redirectCoreCheck(MethodCallContext context) {
        Object receiver = context.getCallReceiver();
        if (Tags.THEME_CORE.equals(context.getCallArg(0)) && receiver instanceof LocationAPI
                && ((LocationAPI) receiver).hasTag(ClusterGenerator.TAG_CLUSTER)) {
            context.setResult(false);
            return;
        }
        context.setResult(context.call());
    }
}
