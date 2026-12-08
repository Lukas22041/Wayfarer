package wayfarer.patches.clusters;

import org.lwjgl.util.vector.Vector;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.missions.DelayedFleetEncounter;
import com.fs.starfarer.api.util.Misc;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import wayfarer.procgen.clusters.ClusterDistance;
import wayfarer.procgen.clusters.ClusterGenerator;

/**
 * Follow-up fleets wait for the player to be near a core market (within 5000 units), in midrange (within 23 LY of the
 * core centre) or in the fringe. Cluster markets count as core markets, and the area around clusters as midrange.
 * One hasTag check decides both "core market" and "averaged into the core centre", so the centre is recomputed
 * without the clusters.
 */
@Patch(target = @ClassMatch(subtype = DelayedFleetEncounter.CanSpawnFleetConditionChecker.class))
public class ClusterDelayedEncounterPatch {

    public static final float CLUSTER_MIDRANGE_LY = 10f;
    /** Vanilla's local fringeRange in isPlayerInRightRangeBand. */
    public static final float VANILLA_FRINGE_RANGE = 46000f;

    private static final String CORE_CENTER_KEY = "wayfarer_dfeCoreCenter";

    @RedirectMethodCall(target = @MethodMatch(methodName = "isPlayerInRightRangeBand", parameterCount = 1),
            call = @MethodMatch(methodName = "hasTag", parameterCount = 1),
            owner = @ClassMatch(subtype = LocationAPI.class))
    public static void redirectCoreTag(MethodCallContext context) {
        boolean result = (Boolean) context.call();
        if (!result && Tags.THEME_CORE_POPULATED.equals(context.getCallArg(0))) {
            result = ((LocationAPI) context.getCallReceiver()).hasTag(ClusterGenerator.TAG_CLUSTER);
        }
        context.setResult(result);
    }

    // coreCenter.scale(1f / count), the one scale call in the method
    @RedirectMethodCall(target = @MethodMatch(methodName = "isPlayerInRightRangeBand", parameterCount = 1),
            call = @MethodMatch(methodName = "scale", parameterCount = 1),
            owner = @ClassMatch(subtype = Vector.class))
    public static void redirectCoreCenter(MethodCallContext context) {
        Object result = context.call();
        Vector2f coreCenter = context.getInferredCallReceiver();
        coreCenter.set(computeVanillaCoreCenter());
        context.getData().putWeak(CORE_CENTER_KEY, coreCenter);
        context.setResult(result);
    }

    // Only the distFromCore call, recognised by the core centre it measures from; the market distance calls pass through.
    @RedirectMethodCall(target = @MethodMatch(methodName = "isPlayerInRightRangeBand", parameterCount = 1),
            call = @MethodMatch(methodName = "getDistance", parameterTypes = {Vector2f.class, Vector2f.class}),
            owner = @ClassMatch(type = Misc.class))
    public static void redirectDistFromCore(MethodCallContext context) {
        float dist = (Float) context.call();
        if (context.getCallArg(0) == context.getData().get(CORE_CENTER_KEY)) {
            float clusterMult = VANILLA_FRINGE_RANGE / (CLUSTER_MIDRANGE_LY * Misc.getUnitsPerLightYear());
            dist = ClusterDistance.withClusters(dist, (Vector2f) context.getCallArg(1), clusterMult);
        }
        context.setResult(dist);
    }

    /** Vanilla's centre: the average position of non-hidden markets in THEME_CORE_POPULATED systems. */
    private static Vector2f computeVanillaCoreCenter() {
        Vector2f center = new Vector2f();
        int count = 0;
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            if (market.isHidden()) continue;
            if (!market.getContainingLocation().hasTag(Tags.THEME_CORE_POPULATED)) continue;
            Vector2f.add(center, market.getLocationInHyperspace(), center);
            count++;
        }
        if (count > 0) center.scale(1f / count);
        return center;
    }
}
