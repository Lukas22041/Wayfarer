package wayfarer;

import com.fs.starfarer.api.GameState;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.impl.campaign.econ.impl.Cryorevival;
import com.fs.starfarer.api.impl.campaign.econ.impl.ItemEffectsRepo;

import lunalib.lunaSettings.LunaSettings;
import lunalib.lunaSettings.LunaSettingsListener;
import wayfarer.terrain.WayfarerHyperspaceTerrainPlugin;

/** Wayfarer's LunaLib settings, re-read whenever the player saves them. */
public class WayfarerSettings implements LunaSettingsListener {

    public static final String MOD_ID = "wayfarer";
    /** Read by the cryosleeper and hypershunt dialogs in rules.csv. */
    public static final String COLONY_STRUCTURE_RANGE_KEY = "$wayfarer_colonyStructureRange";

    public static boolean mapFilterNames;
    public static boolean upscaledHyperspace;
    public static int waystarCount;
    public static int colonyStructureRange;
    public static boolean debugRoutesFilter;

    public WayfarerSettings() {
        applySettings();
    }

    @Override
    public void settingsChanged(String modID) {
        if (MOD_ID.equals(modID)) applySettings();
    }

    private void applySettings() {
        mapFilterNames = LunaSettings.getBoolean(MOD_ID, "wayfarer_mapFilterNames");
        upscaledHyperspace = LunaSettings.getBoolean(MOD_ID, "wayfarer_upscaledHyperspace");
        waystarCount = LunaSettings.getInt(MOD_ID, "wayfarer_waystarCount");
        colonyStructureRange = LunaSettings.getInt(MOD_ID, "wayfarer_colonyStructureRange");
        debugRoutesFilter = LunaSettings.getBoolean(MOD_ID, "wayfarer_debugRoutesFilter");
        WayfarerHyperspaceTerrainPlugin.applyTexturesToSector();
        applyColonyStructureRange();
    }

    private static void applyColonyStructureRange() {
        Cryorevival.MAX_BONUS_DIST_LY = colonyStructureRange;
        ItemEffectsRepo.CORONAL_TAP_LIGHT_YEARS = colonyStructureRange;
        ItemEffectsRepo.CORONAL_TAP_RANGE = "coronal hypershunt within " + colonyStructureRange + " light-years";
        if (Global.getCurrentState() == GameState.CAMPAIGN) applyColonyStructureRangeToMemory();
    }

    public static void applyColonyStructureRangeToMemory() {
        Global.getSector().getMemoryWithoutUpdate().set(COLONY_STRUCTURE_RANGE_KEY, colonyStructureRange);
    }
}
