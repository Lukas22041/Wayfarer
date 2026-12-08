package wayfarer.patches.clusters;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.util.Misc;

import patchlib.api.context.BeforeContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Before;
import patchlib.api.patch.Patch;
import wayfarer.procgen.clusters.ClusterGenerator;

/**
 * Cluster systems are tagged as core worlds, but must not stretch the core worlds extent ($coreWorldsMin/Max/Center),
 * which hyperspace encounters and sensor ghosts use as "distance from the core".
 *
 * Replaces the body with a copy of Misc.computeCoreWorldsExtent (0.98.5a-RC9), changes are marked with "Wayfarer:".
 * CoreScript calls it every frame, so this replaces the loop once instead of redirecting each hasTag call in it.
 */
@Patch(target = @ClassMatch(type = Misc.class))
public class ClusterCoreExtentPatch {

    @Before(target = @MethodMatch(methodName = "computeCoreWorldsExtent", parameterCount = 0))
    public static void beforeComputeCoreWorldsExtent(BeforeContext context) {
        if (context.isSkipOriginal()) return;

        Vector2f min = new Vector2f();
        Vector2f max = new Vector2f();
        for (StarSystemAPI curr : Global.getSector().getStarSystems()) {
            // Wayfarer: cluster systems don't count as core
            if (curr.hasTag(Tags.THEME_CORE) && !curr.hasTag(ClusterGenerator.TAG_CLUSTER)) {
                Vector2f loc = curr.getLocation();
                min.x = Math.min(min.x, loc.x);
                min.y = Math.min(min.y, loc.y);
                max.x = Math.max(max.x, loc.x);
                max.y = Math.max(max.y, loc.y);
            }
        }

        Vector2f core = Vector2f.add(min, max, new Vector2f());
        core.scale(0.5f);

        Global.getSector().getMemoryWithoutUpdate().set("$coreWorldsMin", min);
        Global.getSector().getMemoryWithoutUpdate().set("$coreWorldsMax", max);
        Global.getSector().getMemoryWithoutUpdate().set("$coreWorldsCenter", core);

        context.skipOriginal(null);
    }
}
