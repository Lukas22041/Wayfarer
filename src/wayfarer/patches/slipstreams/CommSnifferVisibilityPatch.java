package wayfarer.patches.slipstreams;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.velfield.SlipstreamVisibilityManager;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import wayfarer.terrain.SlipstreamDetection;

/** Colonies in a system with a comm sniffer reveal slipstreams around them like player colonies. */
@Patch(target = @ClassMatch(type = SlipstreamVisibilityManager.class))
public class CommSnifferVisibilityPatch {

    @RedirectMethodCall(target = @MethodMatch(methodName = "updateSlipstreamVisibility", parameterCount = 2),
            call = @MethodMatch(methodName = "isPlayerOwned", parameterCount = 0),
            owner = @ClassMatch(subtype = MarketAPI.class))
    public static void redirectPlayerOwned(MethodCallContext context) {
        if (context.getCallReceiver() instanceof MarketAPI market && SlipstreamDetection.hasCommSniffer(market)) {
            context.setResult(true);
            return;
        }
        context.setResult(context.call());
    }
}
