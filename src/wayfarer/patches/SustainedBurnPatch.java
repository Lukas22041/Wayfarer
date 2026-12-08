package wayfarer.patches;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.combat.MutableStat;
import com.fs.starfarer.api.impl.campaign.abilities.SustainedBurnAbility;

import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import wayfarer.entities.waystar.WaystarTerrainPlugin;

/**
 * Hidden extra of the waystar maneuverability bonus: Sustained Burn's acceleration penalty is reduced by the same
 * fraction. Matches subtypes, since some mods replace the ability with a modified subclass.
 */
@Patch(target = @ClassMatch(subtype = SustainedBurnAbility.class))
public class SustainedBurnPatch {

    @RedirectMethodCall(target = @MethodMatch(methodName = "applyEffect", parameterTypes = {float.class, float.class}),
            call = @MethodMatch(methodName = "modifyMult"),
            owner = @ClassMatch(subtype = MutableStat.class))
    public static void redirectModifyMult(MethodCallContext context) {
        CampaignFleetAPI fleet = ((SustainedBurnAbility) context.getSelf()).getFleet();
        if (fleet == null || context.getCallReceiver() != fleet.getStats().getAccelerationMult()) {
            context.setResult(context.call());
            return;
        }

        float mult = (float) context.getCallArg(1);
        float bonus = WaystarTerrainPlugin.getEfficiency(fleet);
        if (mult < 1f && bonus > 0f) {
            context.setCallArg(1, 1f - (1f - mult) * (1f - bonus));
        }
        context.setResult(context.call());
    }
}
