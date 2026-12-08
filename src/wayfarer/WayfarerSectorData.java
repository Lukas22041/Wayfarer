package wayfarer;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.lwjgl.util.vector.Vector2f;

import wayfarer.map.MapFilter;

/**
 * Per-save data, stored in the sector's memory. Get it through {@link WayfarerUtils#getSectorData()}.
 * Not meant for everything: normal non-transient scripts can still store their own data when that fits better.
 */
public class WayfarerSectorData {

    public static final String MEMORY_KEY = "$wayfarer_sectorData";

    public Set<MapFilter> enabledMapFilters = EnumSet.noneOf(MapFilter.class);

    /** Hyperspace locations of every cluster system, filled when the clusters are generated. */
    public List<Vector2f> clusterSystemLocations = new ArrayList<Vector2f>();
}
