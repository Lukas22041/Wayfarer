package wayfarer.patches;

import java.util.Set;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CoreUITabId;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.campaign.CustomCampaignEntity;

import patchlib.api.context.BeforeContext;
import patchlib.api.context.Context;
import patchlib.api.context.FieldReadContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.FieldMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Before;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectFieldRead;
import patchlib.api.query.FieldQuery;
import patchlib.api.spec.FieldQuerySpec;
import wayfarer.procgen.clusters.ClusterGenerator;
import wayfarer.procgen.clusters.ClusterPlacement;

/**
 * Always shows the core worlds label and the cluster labels on the intel tab's maps, a little fainter than normal.
 * Vanilla hides such labels whenever the map params carry a constellation set, which the intel tab always does.
 * Host: the label method of the map's custom entity icon, matched like {@link WaystarMapIconPatch} (0.98.5a-RC9:
 * {@code com.fs.starfarer.coreui.oOOO.J.new(float, float, boolean)}, the class's only void (float, float, boolean)).
 */
@Patch(target = @ClassMatch(packageName = "com.fs.starfarer.coreui", packageRecursive = true,
        fieldMatches = @FieldMatch(type = CustomCampaignEntity.class)))
public class IntelMapLabelPatch {

    private static final float ALPHA_MULT = 0.65f;

    private static final FieldQuerySpec ICON_ENTITY = FieldQuery.create().type(SectorEntityToken.class).build();

    @Before(target = @MethodMatch(parameterTypes = {float.class, float.class, boolean.class}, returnType = void.class))
    public static void beforeRenderLabel(BeforeContext context) {
        if (context.isMostDerivedCall() && isShownLabel(context)) {
            context.setArg(1, (Float) context.getArg(1) * ALPHA_MULT);
        }
    }

    /** The map params' constellation set (0.98.5a-RC9: {@code void.o.String}), the only {@code Set} read in the host. */
    @RedirectFieldRead(target = @MethodMatch(parameterTypes = {float.class, float.class, boolean.class}, returnType = void.class),
            field = @FieldMatch(type = Set.class),
            owner = @ClassMatch(packageName = "com.fs.starfarer.coreui", packageRecursive = true))
    public static void redirectConstellationSet(FieldReadContext context) {
        Object result = context.read();
        if (result != null && isShownLabel(context)) result = null;
        context.setResult(result);
    }

    private static boolean isShownLabel(Context context) {
        if (Global.getSector().getCampaignUI().getCurrentCoreTab() != CoreUITabId.INTEL) return false;
        SectorEntityToken entity = context.<SectorEntityToken>getField(ICON_ENTITY).get();
        return ClusterPlacement.CORE_LABEL_ID.equals(entity.getId())
                || ClusterGenerator.LABEL_TYPES.contains(entity.getCustomEntityType());
    }
}
