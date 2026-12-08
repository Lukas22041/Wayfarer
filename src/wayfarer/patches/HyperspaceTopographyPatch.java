package wayfarer.patches;

import java.awt.Color;

import com.fs.starfarer.api.impl.campaign.intel.events.ht.HyperspaceTopographyEventIntel;
import com.fs.starfarer.api.impl.campaign.intel.events.ht.HyperspaceTopographyEventIntel.Stage;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import wayfarer.entities.waystar.WaystarTerrainPlugin;
import wayfarer.terrain.SlipstreamDetection;

/**
 * Adds Wayfarer's additions to the stage texts in their description and tooltip: a paragraph about comm sniffer detection
 * after Slipstream Detection's, and the higher waystar fuel efficiency and maneuverability appended to Hyperfield
 * Optimization's. Vanilla's branches for both stages in {@code addStageDesc} write a single
 * {@code addPara(String, float, Color, String...)}.
 */
@Patch(target = @ClassMatch(subtype = HyperspaceTopographyEventIntel.class))
public class HyperspaceTopographyPatch {

    @RedirectMethodCall(target = @MethodMatch(methodName = "addStageDesc", parameterCount = 4),
            call = @MethodMatch(methodName = "addPara", parameterTypes = {String.class, float.class, Color.class, String[].class}),
            owner = @ClassMatch(subtype = TooltipMakerAPI.class))
    public static void redirectAddPara(MethodCallContext context) {
        Object stage = context.getArg(1);
        if (stage == Stage.SLIPSTREAM_DETECTION) {
            context.setResult(context.call());
            TooltipMakerAPI tooltip = (TooltipMakerAPI) context.getCallReceiver();
            tooltip.addPara("%s installed in Comm Relays provide you the slipstream detection of colonies from within the starsystem, but at only %s of the effective range.",
                    10f, Misc.getHighlightColor(), "Comm Sniffers", Math.round(SlipstreamDetection.COMM_SNIFFER_DETECTION_RANGE_MULT * 100f) + "%");
            return;
        }
        if (stage != Stage.HYPERFIELD_OPTIMIZATION) {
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
