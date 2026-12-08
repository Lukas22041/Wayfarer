package wayfarer.patches;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.comm.CommMessageAPI;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;

import patchlib.api.context.AfterContext;
import patchlib.api.context.Context;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;
import patchlib.api.query.FieldQuery;
import patchlib.api.query.MethodQuery;
import patchlib.api.ref.MethodRef;
import patchlib.api.spec.FieldQuerySpec;
import patchlib.api.spec.MethodQuerySpec;
import wayfarer.map.MapFilter;
import wayfarer.map.MapIntelIcons;
import wayfarer.map.SectorMapFilterBar;

/**
 * Adds Wayfarer's map filters to the sector map of the core UI.
 * <p>
 * The target is the game's {@link SectorMapAPI} implementation, the map screen (0.98.5a-RC9:
 * {@code com.fs.starfarer.coreui.oOOO.void}, a name that changes between builds). Its {@code tabOpened()} is only
 * called when the core UI opens the map tab, never for maps embedded in intel, dialogs or pickers.
 * <p>
 * Intel icons reuse the map widget's {@code addIntelData}/{@code removeIntelData}, the list the intel tab's map
 * fills. Their parameter is an obfuscated data holder with public fields of stable types (comm message with the
 * icon, intel plugin, map location, tooltip width); its class is read off the {@code addIntelData} handle.
 * <p>
 * Inferred targets: {@code tabOpened}, {@code getFilter}, {@code getMap}, {@code getScroller}, {@code addIntelData},
 * {@code removeIntelData}, {@code getIntelDataEntity}, {@code getLocation}, and the data holder's field types.
 */
@Patch(target = @ClassMatch(subtype = SectorMapAPI.class))
public class SectorMapTabPatch {

    private static final MethodQuerySpec GET_FILTER = MethodQuery.create().methodName("getFilter").parameterCount(0).build();
    private static final MethodQuerySpec GET_MAP = MethodQuery.create().methodName("getMap").parameterCount(0).build();
    private static final MethodQuerySpec GET_SCROLLER = MethodQuery.create().methodName("getScroller").parameterCount(0).build();
    private static final MethodQuerySpec ADD_INTEL_DATA = MethodQuery.create().methodName("addIntelData").parameterCount(1).build();
    private static final MethodQuerySpec REMOVE_INTEL_DATA = MethodQuery.create().methodName("removeIntelData").parameterCount(1).build();
    private static final MethodQuerySpec GET_INTEL_DATA_ENTITY = MethodQuery.create().methodName("getIntelDataEntity").parameterCount(1).build();
    private static final MethodQuerySpec GET_LOCATION = MethodQuery.create().methodName("getLocation").parameterCount(0).build();

    private static final FieldQuerySpec DATA_MESSAGE = FieldQuery.create().subtype(CommMessageAPI.class).build();
    private static final FieldQuerySpec DATA_INTEL = FieldQuery.create().type(IntelInfoPlugin.class).build();
    private static final FieldQuerySpec DATA_LOCATION = FieldQuery.create().type(SectorEntityToken.class).build();
    private static final FieldQuerySpec DATA_TOOLTIP_WIDTH = FieldQuery.create().type(float.class).build();

    // The intel tab's map uses 350 - 40 - 20 - 4 * 2 (EventsPanel).
    private static final float ICON_TOOLTIP_WIDTH = 282f;

    @After(target = @MethodMatch(methodName = "tabOpened", parameterCount = 0))
    public static void afterTabOpened(AfterContext context) {
        if (!context.isMostDerivedCall()) return;
        if (!(context.getSelf() instanceof UIPanelAPI screen) || !(context.getSelf() instanceof SectorMapAPI mapApi)) return;

        // The filter row is only added to the screen when the map params ask for it; without it there is no
        // space below the map.
        UIPanelAPI filterRow = context.getMethod(GET_FILTER).call();
        if (!screen.getChildrenCopy2().contains(filterRow)) return;

        Object map = context.getMethod(GET_MAP).call();

        MethodRef addIntelData = context.getMethod(ADD_INTEL_DATA, map);
        MapIntelIcons icons = new MapIntelIcons(addIntelData, context.getMethod(REMOVE_INTEL_DATA, map),
                context.getMethod(GET_INTEL_DATA_ENTITY, map));
        MethodHandle createData = findDataConstructor(addIntelData);
        for (MapFilter filter : MapFilter.values()) {
            for (IntelInfoPlugin intel : filter.getIntel(mapApi)) {
                SectorEntityToken location = intel.getMapLocation(mapApi);
                if (location == null || !MapFilter.isShownOnMap(location)) continue;
                icons.add(filter, intel, location, () -> createIconData(context, createData, intel, location));
            }
        }

        new SectorMapFilterBar(screen, filterRow, icons, context.getMethod(GET_LOCATION, map));
        keepGapAboveBar(context, filterRow);
    }

    /**
     * The bar is taller than vanilla's filter row; shrink the map area (top-anchored) by the difference so the gap
     * between the map and the bar stays the same as above the filter row.
     */
    private static void keepGapAboveBar(AfterContext context, UIPanelAPI filterRow) {
        float extra = SectorMapFilterBar.BUTTON_HEIGHT - filterRow.getPosition().getHeight();
        if (extra <= 0f) return;
        UIComponentAPI mapArea = context.getMethod(GET_SCROLLER).call();
        PositionAPI p = mapArea.getPosition();
        p.setSize(p.getWidth(), p.getHeight() - extra);
    }

    private static MethodHandle findDataConstructor(MethodRef addIntelData) {
        // The ref is bound to the map, so parameter 0 is the data holder.
        Class<?> dataClass = addIntelData.handle().type().parameterType(0);
        try {
            return MethodHandles.publicLookup().findConstructor(dataClass, MethodType.methodType(void.class));
        } catch (NoSuchMethodException | IllegalAccessException e) {
            throw new RuntimeException("Wayfarer: no public no-arg constructor on the map's intel icon data " + dataClass, e);
        }
    }

    /** Same fields EventsPanel fills for each intel icon on its map. */
    private static Object createIconData(Context context, MethodHandle createData, IntelInfoPlugin intel,
                                         SectorEntityToken location) {
        Object data;
        try {
            data = createData.invoke();
        } catch (Throwable t) {
            throw new RuntimeException("Wayfarer: could not create map intel icon data", t);
        }

        CommMessageAPI message = Global.getFactory().createMessage();
        message.setSmallIcon(intel.getIcon());

        context.getField(DATA_MESSAGE, data).set(message);
        context.getField(DATA_INTEL, data).set(intel);
        context.getField(DATA_LOCATION, data).set(location);
        context.getField(DATA_TOOLTIP_WIDTH, data).set(ICON_TOOLTIP_WIDTH);
        return data;
    }
}
