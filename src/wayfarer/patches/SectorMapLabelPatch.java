package wayfarer.patches;

import com.fs.starfarer.api.campaign.JumpPointAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.procgen.Constellation;
import com.fs.starfarer.api.ui.MapFilterData;
import com.fs.starfarer.api.util.Misc;

import patchlib.api.context.FieldReadContext;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.FieldMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectFieldRead;
import patchlib.api.patch.RedirectMethodCall;
import patchlib.api.query.FieldQuery;
import patchlib.api.spec.FieldQuerySpec;
import wayfarer.WayfarerSettings;
import wayfarer.map.SectorMapFilterBar;

/**
 * On the core map, always shows the labels of systems and constellations Wayfarer's icons point at, like the intel
 * tab's map. System labels are treated as hovered (the hover fader's {@code isFadingIn()}), constellation labels as
 * if the constellations filter were on. Hosts: the icons' label method (0.98.5a-RC9:
 * {@code com.fs.starfarer.coreui.oOOO.B.new(float, float, boolean)} and overrides). Off with the
 * {@code wayfarer_mapFilterNames} setting.
 */
@Patch(target = @ClassMatch(packageName = "com.fs.starfarer.coreui", packageRecursive = true,
        methodMatches = @MethodMatch(parameterTypes = {float.class, float.class, boolean.class}, returnType = void.class)))
public class SectorMapLabelPatch {

    private static final FieldQuerySpec ICON_ENTITY = FieldQuery.create().type(SectorEntityToken.class).build();

    @RedirectMethodCall(target = @MethodMatch(parameterTypes = {float.class, float.class, boolean.class}, returnType = void.class),
            call = @MethodMatch(methodName = "isFadingIn", parameterCount = 0),
            owner = @ClassMatch(typeName = "com.fs.graphics.util.Fader"))
    public static void redirectHoverCheck(MethodCallContext context) {
        boolean result = (Boolean) context.call();
        SectorMapFilterBar bar = SectorMapFilterBar.getRendering();
        if (!result && bar != null && WayfarerSettings.mapFilterNames) {
            StarSystemAPI system = getSystem(context.<SectorEntityToken>getField(ICON_ENTITY).get());
            result = system != null && bar.getIcons().isTargeted(system);
        }
        context.setResult(result);
    }

    @RedirectFieldRead(target = @MethodMatch(parameterTypes = {float.class, float.class, boolean.class}, returnType = void.class),
            field = @FieldMatch(fieldName = "constellations"),
            owner = @ClassMatch(type = MapFilterData.class))
    public static void redirectConstellationsFilter(FieldReadContext context) {
        boolean result = (Boolean) context.read();
        SectorMapFilterBar bar = SectorMapFilterBar.getRendering();
        if (!result && bar != null && WayfarerSettings.mapFilterNames) {
            SectorEntityToken entity = context.<SectorEntityToken>getField(ICON_ENTITY).get();
            result = entity.getCustomData().get("constellation") instanceof Constellation constellation
                    && bar.getIcons().isTargeted(constellation);
        }
        context.setResult(result);
    }

    /** System icons on the hyperspace map belong to the system's star anchor or hyperspace anchor. */
    private static StarSystemAPI getSystem(SectorEntityToken entity) {
        if (entity instanceof JumpPointAPI jumpPoint && jumpPoint.isStarAnchor()) return jumpPoint.getDestinationStarSystem();
        if (Misc.isHyperspaceAnchor(entity)) return Misc.getStarSystemForAnchor(entity);
        return null;
    }
}
