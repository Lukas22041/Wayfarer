package wayfarer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ModSpecAPI;

import lunalib.lunaSettings.LunaSettings;
import wayfarer.entities.waystar.WaystarSlipstreamBlocker;
import wayfarer.entities.waystar.encounter.WaystarEncounters;
import wayfarer.procgen.WaystarPlacement;
import wayfarer.terrain.SlipstreamDetection;

public class WayfarerModPlugin extends BaseModPlugin {

    /** Mods that also replace sector generation. */
    public static final List<String> INCOMPATIBLE_MOD_IDS = Arrays.asList(
            "WideHorizons",
            "Adjusted Sector",
            "ProcGenConfigs"
    );

    @Override
    public void onApplicationLoad() {
        checkForIncompatibilities();
        LunaSettings.addSettingsListener(new WayfarerSettings());
        WaystarEncounters.addCreators();
    }

    @Override
    public void onNewGameAfterEconomyLoad() {
        // After the core lifecycle plugin's onNewGameAfterEconomyLoad, which tags untagged systems as THEME_CORE.
        WaystarPlacement.generate();
        // Before the new game's time pass, which already forms streams.
        WaystarSlipstreamBlocker.register();
    }

    @Override
    public void onGameLoad(boolean newGame) {
        WaystarEncounters.addPointProvider();
        WayfarerSettings.applyColonyStructureRangeToMemory();
        SlipstreamDetection.register();
    }

    protected void checkForIncompatibilities() {
        List<ModSpecAPI> incompatibleMods = new ArrayList<ModSpecAPI>();
        for (ModSpecAPI mod : Global.getSettings().getModManager().getEnabledModsCopy()) {
            if (INCOMPATIBLE_MOD_IDS.contains(mod.getId())) {
                incompatibleMods.add(mod);
            }
        }

        if (incompatibleMods.isEmpty()) return;

        StringBuilder text = new StringBuilder();
        text.append("The \"Wayfarer\" mod is incompatible with some of the mods shown below due to modifying the same features.");
        text.append("\n\n");
        for (ModSpecAPI mod : incompatibleMods) {
            text.append(" - \"").append(mod.getName()).append("\"\n");
        }
        text.append("\n");
        text.append("Disable those mods, or \"Wayfarer\" to get the game launchable.");

        throw new RuntimeException(text.toString());
    }
}
