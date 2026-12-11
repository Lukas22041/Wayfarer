package wayfarer;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;

public final class WayfarerUtils {

    private WayfarerUtils() {
    }

    /**
     * The current save's {@link WayfarerSectorData}, created on first use. Only valid while a campaign is loaded.
     */
    public static WayfarerSectorData getSectorData() {
        MemoryAPI memory = Global.getSector().getMemoryWithoutUpdate();
        Object data = memory.get(WayfarerSectorData.MEMORY_KEY);
        if (data instanceof WayfarerSectorData) return (WayfarerSectorData) data;

        WayfarerSectorData created = new WayfarerSectorData();
        memory.set(WayfarerSectorData.MEMORY_KEY, created);
        return created;
    }

    /** The current sector's {@link WayfarerTransientSectorData}, empty again after every load. */
    public static WayfarerTransientSectorData getTransientSectorData() {
        return getSectorData().getTransientData();
    }
}
