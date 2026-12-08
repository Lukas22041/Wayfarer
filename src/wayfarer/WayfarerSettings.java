package wayfarer;

import lunalib.lunaSettings.LunaSettings;
import lunalib.lunaSettings.LunaSettingsListener;
import wayfarer.terrain.WayfarerHyperspaceTerrainPlugin;

/** Wayfarer's LunaLib settings, re-read whenever the player saves them. */
public class WayfarerSettings implements LunaSettingsListener {

    public static final String MOD_ID = "wayfarer";

    public static boolean mapFilterNames;
    public static boolean upscaledHyperspace;
    public static int waystarCount;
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
        debugRoutesFilter = LunaSettings.getBoolean(MOD_ID, "wayfarer_debugRoutesFilter");
        WayfarerHyperspaceTerrainPlugin.applyTexturesToSector();
    }
}
