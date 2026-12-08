package wayfarer.patches;

import java.awt.Color;
import java.util.List;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CoreUITabId;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.campaign.econ.impl.Cryorevival;
import com.fs.starfarer.api.impl.campaign.econ.impl.ItemEffectsRepo;
import com.fs.starfarer.api.impl.campaign.intel.misc.CryosleeperIntel;
import com.fs.starfarer.api.impl.campaign.intel.misc.MapMarkerIntel;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;

import patchlib.api.context.AfterContext;
import patchlib.api.context.BeforeContext;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Before;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import patchlib.api.query.FieldQuery;
import patchlib.api.query.MethodQuery;
import patchlib.api.spec.FieldQuerySpec;
import patchlib.api.spec.MethodQuerySpec;
import wayfarer.map.MapFilter;
import wayfarer.map.RouteDebugRenderer;
import wayfarer.map.SectorMapFilterBar;
import wayfarer.ui.RenderUtils;

/**
 * The map filters on the core UI's sector map widget (0.98.5a-RC9: {@code com.fs.starfarer.coreui.oOOO.H}).
 * {@code renderStuff} draws inside the map's GL transform, where world position {@code p} sits at
 * {@code p * getFactor()}.
 */
@Patch(target = @ClassMatch(subtype = UIPanelAPI.class, packageName = "com.fs.starfarer.coreui", packageRecursive = true,
        methodMatches = @MethodMatch(methodName = "renderStuff", parameterCount = 2)))
public class SectorMapWidgetPatch {

    private static final MethodQuerySpec GET_FACTOR = MethodQuery.create().methodName("getFactor").parameterCount(0).build();
    private static final MethodQuerySpec GET_LOCATION = MethodQuery.create().methodName("getLocation").parameterCount(0).build();
    private static final MethodQuerySpec IS_RADAR_MODE = MethodQuery.create().methodName("isRadarMode").parameterCount(0).build();
    private static final MethodQuerySpec GET_MAP_TAB = MethodQuery.create().methodName("getMapTab").parameterCount(0).build();
    private static final MethodQuerySpec GET_INPUT_MANAGER = MethodQuery.create().methodName("getInputManager").parameterCount(0).build();
    // 0.98.5a-RC9: the input manager's Ô00000(float, float), which also finds intel icons.
    private static final MethodQuerySpec ENTITY_AT_SCREEN_LOCATION = MethodQuery.create()
            .parameterTypes(float.class, float.class).returnType(SectorEntityToken.class).build();
    private static final MethodQuerySpec GET_CORE_UI = MethodQuery.create().methodName("getCoreUI").parameterCount(0).build();
    private static final MethodQuerySpec SET_CURRENT_TAB = MethodQuery.create().methodName("setCurrentTab").parameterCount(2).build();
    private static final FieldQuerySpec ICON_ENTITY = FieldQuery.create().type(SectorEntityToken.class).build();

    private static final Color CRYOSLEEPER_COLOR = new Color(100, 230, 150);
    private static final Color HYPERSHUNT_COLOR = new Color(180, 120, 255);
    // Vanilla's fuel range uses 0.2 for the fill and 0.33 for the ring.
    private static final float RANGE_FILL_ALPHA = 0.1f;
    private static final float RANGE_RING_ALPHA = 0.25f;

    private static SpriteAPI rangeDisc;
    private static boolean backingsDrawn;

    @Before(target = @MethodMatch(methodName = "renderStuff", parameterCount = 2))
    public static void beforeRenderStuff(BeforeContext context) {
        SectorMapFilterBar.setRendering(findCoreMapBar(context));
        backingsDrawn = false;
    }

    private static SectorMapFilterBar findCoreMapBar(BeforeContext context) {
        // The intel tab also calls renderStuff(1, true) once to build icons, outside of rendering.
        if (Boolean.TRUE.equals(context.getArg(1))) return null;
        if (Boolean.TRUE.equals(context.getMethod(IS_RADAR_MODE).call())) return null;
        if (!(context.getMethod(GET_LOCATION).call() instanceof LocationAPI location) || !location.isHyperspace()) return null;
        // Only the core UI's map tab gets the filter bar.
        if (!(context.getMethod(GET_MAP_TAB).call() instanceof UIPanelAPI screen)) return null;
        return SectorMapFilterBar.find(screen);
    }

    /**
     * Draws the icon backings between the terrain and the icon passes, which go through this one call
     * (0.98.5a-RC9: {@code B.class(float, float)}). The terrain can't draw them: the map caches it in a display list.
     */
    @RedirectMethodCall(target = @MethodMatch(methodName = "renderStuff", parameterCount = 2),
            call = @MethodMatch(parameterTypes = {float.class, float.class}, returnType = void.class),
            owner = @ClassMatch(packageName = "com.fs.starfarer.coreui", packageRecursive = true))
    public static void redirectIconRender(MethodCallContext context) {
        SectorMapFilterBar bar = SectorMapFilterBar.getRendering();
        if (bar != null && !backingsDrawn
                && context.getField(ICON_ENTITY, context.getCallReceiver()).get() instanceof SectorEntityToken entity
                && !entity.hasTag("terrain")) {
            backingsDrawn = true;
            bar.getIcons().renderBacking((Float) context.getCallArg(0), (Float) context.getCallArg(1));
        }
        context.call();
    }

    /** Vanilla draws the fuel range after renderStuff too. */
    @After(target = @MethodMatch(methodName = "renderStuff", parameterCount = 2))
    public static void afterRenderStuff(AfterContext context) {
        if (SectorMapFilterBar.getRendering() == null) return;
        SectorMapFilterBar.setRendering(null);

        float factor = context.getMethod(GET_FACTOR).<Float>call();
        float alphaMult = (Float) context.getArg(0);
        if (MapFilter.COLONY_STRUCTURES.isEnabled()) renderColonyStructureRanges(factor, alphaMult);
        if (MapFilter.DEBUG_ROUTES.isEnabled()) RouteDebugRenderer.render(factor, alphaMult);
    }

    private static void renderColonyStructureRanges(float factor, float alphaMult) {
        if (rangeDisc == null) rangeDisc = Global.getSettings().getSprite("systemMap", "radar_mask");
        float unitsPerLY = Global.getSettings().getUnitsPerLightYear();

        for (IntelInfoPlugin intel : MapFilter.COLONY_STRUCTURES.getIntel(null)) {
            if (!(intel instanceof MapMarkerIntel marker) || marker.getEntity() == null) continue;
            SectorEntityToken entity = marker.getEntity();
            if (!MapFilter.isShownOnMap(entity)) continue;

            boolean cryosleeper = intel instanceof CryosleeperIntel;
            float rangeLY = cryosleeper ? Cryorevival.MAX_BONUS_DIST_LY : ItemEffectsRepo.CORONAL_TAP_LIGHT_YEARS;
            Color color = cryosleeper ? CRYOSLEEPER_COLOR : HYPERSHUNT_COLOR;

            float x = entity.getLocationInHyperspace().x * factor;
            float y = entity.getLocationInHyperspace().y * factor;
            float radius = rangeLY * unitsPerLY * factor;

            rangeDisc.setColor(color);
            rangeDisc.setSize(radius * 2f, radius * 2f);
            rangeDisc.setAlphaMult(alphaMult * RANGE_FILL_ALPHA);
            rangeDisc.setNormalBlend();
            rangeDisc.renderAtCenter(x, y);

            RenderUtils.drawCircle(x, y, radius, 1.5f, color, alphaMult * RANGE_RING_ALPHA);
        }
    }

    /** Vanilla only handles a left click on an intel icon through a listener the intel tab's map sets. */
    @Before(target = @MethodMatch(methodName = "processInputImpl", parameterCount = 1))
    public static void beforeProcessInputImpl(BeforeContext context) {
        if (!context.isMostDerivedCall()) return;
        if (!(context.getArg(0) instanceof List<?> events)) return;

        for (Object item : events) {
            if (!(item instanceof InputEventAPI event) || event.isConsumed() || !event.isLMBDownEvent()) continue;
            // Ctrl-click in dev mode moves the fleet.
            if (event.isCtrlDown() && Global.getSettings().isDevMode()) continue;

            if (!(context.getMethod(GET_MAP_TAB).call() instanceof UIPanelAPI screen)) return;
            SectorMapFilterBar bar = SectorMapFilterBar.find(screen);
            if (bar == null) return;
            Object inputManager = context.getMethod(GET_INPUT_MANAGER).call();
            if (inputManager == null) return;

            Object entity = context.getMethod(ENTITY_AT_SCREEN_LOCATION, inputManager).call(event.getX(), event.getY());
            if (!(entity instanceof SectorEntityToken token)) continue;
            IntelInfoPlugin intel = bar.getIcons().getShownIntel(token);
            if (intel == null) continue;

            event.consume();
            Global.getSoundPlayer().playUISound("ui_button_pressed", 1f, 1f);
            openInIntelTab(context, screen, intel);
            return;
        }
    }

    /** CampaignUIAPI.showCoreUITab drops the intel while docked, so the map screen's core UI is used instead. */
    private static void openInIntelTab(BeforeContext context, UIPanelAPI screen, IntelInfoPlugin intel) {
        Object coreUI = context.getMethod(GET_CORE_UI, screen).call();
        if (coreUI == null) {
            Global.getSector().getCampaignUI().showCoreUITab(CoreUITabId.INTEL, intel);
            return;
        }
        context.getMethod(SET_CURRENT_TAB, coreUI).call(CoreUITabId.INTEL, intel);
    }
}
