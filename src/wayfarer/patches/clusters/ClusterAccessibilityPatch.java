package wayfarer.patches.clusters;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;

import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;
import wayfarer.procgen.clusters.ClusterDistance;

/**
 * Vanilla's "Proximity/Isolation from other colonies" accessibility only measures the distance to the economy's
 * size-weighted center of mass, which sits in the core worlds. Clusters count as a second center, with their distance
 * offset so the bonus near them is a bit lower than near the core.
 * Also covers the accessibility preview when establishing a colony.
 */
@Patch(target = @ClassMatch(typeName = "com.fs.starfarer.campaign.econ.reach.CommodityMarketData"))
public class ClusterAccessibilityPatch {

    public static final float CLUSTER_DISTANCE_OFFSET_LY = 10f;

    @After(target = @MethodMatch(methodName = "computeBaseAccessibility", parameterCount = 2))
    public static void afterComputeBaseAccessibility(AfterContext context) {
        MarketAPI market = (MarketAPI) context.getArg(0);
        Vector2f loc = market.getLocationInHyperspace();
        if (loc == null) return;

        float base = Global.getSettings().getFloat("accessibilityBaseValue");
        float lyPerPoint = Global.getSettings().getFloat("accessibilityDistFromCOM");
        float distLY = ClusterDistance.getDistanceToNearestCluster(loc) / Global.getSettings().getUnitsPerLightYear();

        float clusterValue = Math.round((base - (distLY + CLUSTER_DISTANCE_OFFSET_LY) / lyPerPoint) * 100f) / 100f;
        float current = (Float) context.getReturnValue();
        if (clusterValue > current) context.setReturnValue(clusterValue);
    }
}
