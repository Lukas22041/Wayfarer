package wayfarer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ModSpecAPI;
import com.fs.starfarer.api.impl.campaign.econ.impl.Cryorevival;
import com.fs.starfarer.api.impl.campaign.econ.impl.ItemEffectsRepo;

import lunalib.lunaSettings.LunaSettings;
import wayfarer.entities.waystar.WaystarSlipstreamBlocker;
import wayfarer.entities.waystar.encounter.WaystarEncounters;
import wayfarer.procgen.WaystarPlacement;

public class WayfarerModPlugin extends BaseModPlugin {

    /** Mods that also replace sector generation. */
    public static final List<String> INCOMPATIBLE_MOD_IDS = Arrays.asList(
            "WideHorizons",
            "Adjusted Sector",
            "ProcGenConfigs"
    );

    /** Cryosleeper and hypershunt range, raised for the larger sector (vanilla 10). */
    public static final int COLONY_STRUCTURE_RANGE_LY = 12;

    @Override
    public void onApplicationLoad() {
        checkForIncompatibilities();
        LunaSettings.addSettingsListener(new WayfarerSettings());
        applyColonyStructureRanges();
        WaystarEncounters.addCreators();
    }

    @Override
    public void onNewGameAfterEconomyLoad() {
        // After the core lifecycle plugin's onNewGameAfterEconomyLoad, which tags untagged systems as THEME_CORE.
        WaystarPlacement.generate();
        WaystarSlipstreamBlocker.register();
    }

    @Override
    public void onGameLoad(boolean newGame) {
        WaystarEncounters.addPointProvider();
    }

    protected void applyColonyStructureRanges() {
        Cryorevival.MAX_BONUS_DIST_LY = COLONY_STRUCTURE_RANGE_LY;
        ItemEffectsRepo.CORONAL_TAP_LIGHT_YEARS = COLONY_STRUCTURE_RANGE_LY;
        // Built from CORONAL_TAP_LIGHT_YEARS once when the class loads
        ItemEffectsRepo.CORONAL_TAP_RANGE = "coronal hypershunt within " + COLONY_STRUCTURE_RANGE_LY + " light-years";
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
