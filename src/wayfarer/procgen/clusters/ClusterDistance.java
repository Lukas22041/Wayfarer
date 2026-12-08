package wayfarer.procgen.clusters;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.util.Misc;

import wayfarer.WayfarerUtils;

/**
 * Lets vanilla's "distance from the core" checks count the clusters as well. The distance to a cluster is multiplied
 * by a per-use factor before it is compared, so a cluster's zone can be smaller than the core's.
 */
public class ClusterDistance {

    /** The smaller of coreDistance and the distance to the nearest cluster system times clusterMult. */
    public static float withClusters(float coreDistance, Vector2f locInHyper, float clusterMult) {
        return Math.min(coreDistance, getDistanceToNearestCluster(locInHyper) * clusterMult);
    }

    public static float getDistanceToNearestCluster(Vector2f locInHyper) {
        float min = Float.MAX_VALUE;
        for (Vector2f loc : WayfarerUtils.getSectorData().clusterSystemLocations) {
            min = Math.min(min, Misc.getDistance(loc, locInHyper));
        }
        return min;
    }
}
