package wayfarer.patches;

import java.awt.Color;

import com.fs.starfarer.api.impl.campaign.intel.events.ht.HyperspaceTopographyEventIntel;
import com.fs.starfarer.api.ui.TooltipMakerAPI;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import wayfarer.entities.waystar.WaystarTerrainPlugin;

/**
 * Appends the higher waystar fuel efficiency and maneuverability to the Hyperfield Optimization stage's paragraph, in its description and
 * tooltip. Vanilla's stage branch in {@code addStageDesc} writes a single {@code addPara(String, float, Color, String...)}.
 */
@Patch(target = @ClassMatch(subtype = HyperspaceTopographyEventIntel.class))
public class HyperspaceTopographyPatch {

    @RedirectMethodCall(target = @MethodMatch(methodName = "addStageDesc", parameterCount = 4),
            call = @MethodMatch(methodName = "addPara", parameterTypes = {String.class, float.class, Color.class, String[].class}),
            owner = @ClassMatch(subtype = TooltipMakerAPI.class))
    public static void redirectAddPara(MethodCallContext context) {
        if (context.getArg(1) != HyperspaceTopographyEventIntel.Stage.HYPERFIELD_OPTIMIZATION) {
            context.setResult(context.call());
            return;
        }

        String format = context.getCallArg(0) + " Maximum fuel efficiency and fleet maneuverability gained from waystars increased to %s.";
        String[] original = (String[]) context.getCallArg(3);
        String[] highlights = new String[original.length + 1];
        System.arraycopy(original, 0, highlights, 0, original.length);
        highlights[original.length] = Math.round(WaystarTerrainPlugin.OPTIMIZED_MAX_EFFICIENCY * 100f) + "%";

        context.setResult(context.call(format, context.getCallArg(1), context.getCallArg(2), highlights));
    }
}
