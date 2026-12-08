package wayfarer.map;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.misc.CryosleeperIntel;
import com.fs.starfarer.api.impl.campaign.intel.misc.GateIntel;
import com.fs.starfarer.api.impl.campaign.intel.misc.HypershuntIntel;
import com.fs.starfarer.api.impl.campaign.intel.misc.WarningBeaconIntel;
import com.fs.starfarer.api.ui.SectorMapAPI;

import wayfarer.WayfarerSettings;
import wayfarer.WayfarerUtils;

/** The icon filters Wayfarer adds to the sector map. */
public enum MapFilter {

    IMPORTANT("Important", "important", (intel, map) -> intel.isImportant()),
    BOUNTIES("Bounties", "bounties", (intel, map) -> hasTag(intel, map, Tags.INTEL_BOUNTY)),
    GATES("Gates", "gates", GateIntel.class),
    BEACONS("Beacons", "beacons", WarningBeaconIntel.class),
    COLONY_STRUCTURES("Colony", "colony_structures", CryosleeperIntel.class, HypershuntIntel.class),
    /** Debug, only with its LunaLib setting: draws RouteDebugRenderer, adds no icons. */
    DEBUG_ROUTES("Routes", "important", (intel, map) -> false);

    public static final String SPRITE_CATEGORY = "wayfarer_map_filters";

    private final String label;
    private final String spriteKey;
    private final Class<?>[] intelClasses;
    private final BiPredicate<IntelInfoPlugin, SectorMapAPI> check;

    MapFilter(String label, String spriteKey, Class<?>... intelClasses) {
        this.label = label;
        this.spriteKey = spriteKey;
        this.intelClasses = intelClasses;
        this.check = null;
    }

    MapFilter(String label, String spriteKey, BiPredicate<IntelInfoPlugin, SectorMapAPI> check) {
        this.label = label;
        this.spriteKey = spriteKey;
        this.intelClasses = new Class<?>[0];
        this.check = check;
    }

    public String getLabel() {
        return label;
    }

    public String getSpriteKey() {
        return spriteKey;
    }

    /** Vanilla adds the class based intel once the entity is discovered, so it doubles as the "discovered" check. */
    public List<IntelInfoPlugin> getIntel(SectorMapAPI map) {
        List<IntelInfoPlugin> result = new ArrayList<>();
        if (check != null) {
            for (IntelInfoPlugin intel : Global.getSector().getIntelManager().getIntel()) {
                if (!intel.isHidden() && check.test(intel, map)) result.add(intel);
            }
            return result;
        }
        for (Class<?> intelClass : intelClasses) {
            for (IntelInfoPlugin intel : Global.getSector().getIntelManager().getIntel(intelClass)) {
                if (!intel.isHidden()) result.add(intel);
            }
        }
        return result;
    }

    /** Whether the filter is offered on the map at all. */
    public boolean isAvailable() {
        return this != DEBUG_ROUTES || WayfarerSettings.debugRoutesFilter;
    }

    public boolean isEnabled() {
        return isAvailable() && WayfarerUtils.getSectorData().enabledMapFilters.contains(this);
    }

    public void setEnabled(boolean enabled) {
        if (enabled) WayfarerUtils.getSectorData().enabledMapFilters.add(this);
        else WayfarerUtils.getSectorData().enabledMapFilters.remove(this);
    }

    /** Same check the intel tab's map does before showing an intel icon. */
    public static boolean isShownOnMap(SectorEntityToken location) {
        StarSystemAPI system = location.getStarSystem();
        return system == null || !Boolean.TRUE.equals(system.getDoNotShowIntelFromThisLocationOnMap());
    }

    private static boolean hasTag(IntelInfoPlugin intel, SectorMapAPI map, String tag) {
        Set<String> tags = intel.getIntelTags(map);
        return tags != null && tags.contains(tag);
    }
}
