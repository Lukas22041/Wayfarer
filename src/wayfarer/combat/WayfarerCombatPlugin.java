package wayfarer.combat;

import java.util.List;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin;
import com.fs.starfarer.api.input.InputEventAPI;

import wayfarer.entities.waystar.combat.WaystarCombatPlugin;

/**
 * Wayfarer's only combat plugin registered in settings.json. The game creates a fresh instance for every battle,
 * which adds Wayfarer's other combat plugins on the first frame.
 */
public class WayfarerCombatPlugin extends BaseEveryFrameCombatPlugin {

    private boolean pluginsAdded;

    @Override
    public void advance(float amount, List<InputEventAPI> events) {
        if (!pluginsAdded) {
            pluginsAdded = true;
            Global.getCombatEngine().addPlugin(new WaystarCombatPlugin());
        }
    }
}
