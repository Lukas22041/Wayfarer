package wayfarer.patches.slipstreams;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.intel.events.ht.HyperspaceTopographyEventIntel;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import wayfarer.terrain.SlipstreamDetection;

/**
 * Colonies in a system with a comm sniffer get their slipstream detection range filled in like player colonies,
 * counting sensor arrays of their own faction instead of only the player's.
 */
@Patch(target = @ClassMatch(subtype = HyperspaceTopographyEventIntel.class))
public class CommSnifferDetectionRangePatch {

    @RedirectMethodCall(target = @MethodMatch(methodName = "updateMarketDetectionRanges", parameterCount = 0),
            call = @MethodMatch(methodName = "isPlayerOwned", parameterCount = 0),
            owner = @ClassMatch(subtype = MarketAPI.class))
    public static void redirectPlayerOwned(MethodCallContext context) {
        if (context.getCallReceiver() instanceof MarketAPI market && SlipstreamDetection.hasCommSniffer(market)) {
            context.setResult(true);
            return;
        }
        context.setResult(context.call());
    }

    @RedirectMethodCall(target = @MethodMatch(methodName = "gerSensorArrayBonusFor", parameterCount = 2),
            call = @MethodMatch(methodName = "isPlayerFaction", parameterCount = 0),
            owner = @ClassMatch(subtype = FactionAPI.class))
    public static void redirectArrayFaction(MethodCallContext context) {
        if (context.getArg(0) instanceof MarketAPI market && !market.isPlayerOwned()
                && context.getCallReceiver() instanceof FactionAPI faction
                && faction.getId().equals(market.getFactionId()) && SlipstreamDetection.hasCommSniffer(market)) {
            context.setResult(true);
            return;
        }
        context.setResult(context.call());
    }
}
