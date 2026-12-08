package wayfarer.patches.clusters;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.intel.bases.PirateBaseIntel;
import com.fs.starfarer.api.util.Misc;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import wayfarer.procgen.clusters.ClusterDistance;
import wayfarer.procgen.clusters.ClusterGenerator;

/**
 * A pirate base's target weight falls off from 10 to 20 LY but never below 10%, so core bases would sometimes pick
 * cluster systems (and the reverse). Markets past 20 LY are skipped when a cluster is involved; core to core stays vanilla.
 */
@Patch(target = @ClassMatch(subtype = PirateBaseIntel.class))
public class ClusterPirateTargetPatch {

    public static final float MAX_TARGET_DIST_LY = 20f;

    @RedirectMethodCall(target = @MethodMatch(methodName = "pickTarget", parameterCount = 0),
            call = @MethodMatch(methodName = "affectsMarket", parameterCount = 1),
            owner = @ClassMatch(subtype = PirateBaseIntel.class))
    public static void redirectAffectsMarket(MethodCallContext context) {
        boolean affects = (Boolean) context.call();
        if (affects && isTooFarAcrossClusters((PirateBaseIntel) context.getSelf(), (MarketAPI) context.getCallArg(0))) {
            affects = false;
        }
        context.setResult(affects);
    }

    private static boolean isTooFarAcrossClusters(PirateBaseIntel base, MarketAPI target) {
        StarSystemAPI targetSystem = target.getStarSystem();
        if (targetSystem != null && targetSystem == base.getForceTarget()) return false;

        Vector2f baseLoc = base.getMarket().getLocationInHyperspace();
        if (Misc.getDistanceLY(baseLoc, target.getLocationInHyperspace()) <= MAX_TARGET_DIST_LY) return false;

        boolean targetInCluster = targetSystem != null && targetSystem.hasTag(ClusterGenerator.TAG_CLUSTER);
        boolean baseNearCluster = ClusterDistance.getDistanceToNearestCluster(baseLoc) < baseLoc.length();
        return targetInCluster || baseNearCluster;
    }
}
