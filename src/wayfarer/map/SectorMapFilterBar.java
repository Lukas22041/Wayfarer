package wayfarer.map;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Misc;

import patchlib.api.PatchLib;
import patchlib.api.ref.MethodRef;
import wayfarer.patches.navigation.FleetNavigationPatch;
import wayfarer.patches.navigation.RouteSpawnPlacementPatch;
import wayfarer.ui.WayfarerElement;
import wayfarer.ui.elements.FilterCheckbox;

/** Wayfarer's filters on the core UI map, below the map like vanilla's filters but aligned to the right. */
public class SectorMapFilterBar extends WayfarerElement {

    // Vanilla's checkboxes are 120 x 25; 26 tall centres the 16px icons on whole pixels.
    public static final float BUTTON_WIDTH = 120f;
    public static final float BUTTON_HEIGHT = 26f;
    private static final float PAD = 3f;
    // Least space kept between the filter row and the bar, and between a label and the checkbox edge.
    private static final float ROW_GAP = 10f;
    private static final float MIN_SIDE_PAD = 8f;
    private static final float TOOLTIP_WIDTH = 300f;

    // Weak, so a renderStuff that throws before clearing it can't keep the old map UI alive.
    private static WeakReference<SectorMapFilterBar> rendering = new WeakReference<>(null);

    private final UIPanelAPI screen;
    private final UIPanelAPI filterRow;
    private final MapIntelIcons icons;
    private final MethodRef getMapLocation;
    private final List<FilterCheckbox> checkboxes = new ArrayList<>();
    private final float rightOffset;
    private final float minButtonWidth;
    private float buttonWidth = -1f;

    public SectorMapFilterBar(UIPanelAPI screen, UIPanelAPI filterRow, MapIntelIcons icons, MethodRef getMapLocation) {
        super(screen, 0f, BUTTON_HEIGHT);
        this.screen = screen;
        this.filterRow = filterRow;
        this.icons = icons;
        this.getMapLocation = getMapLocation;
        rightOffset = findGoBackWidth(screen);

        float widestContent = 0f;
        for (MapFilter filter : MapFilter.values()) {
            if (!filter.isAvailable()) continue;
            FilterCheckbox checkbox = new FilterCheckbox(panel, BUTTON_WIDTH, BUTTON_HEIGHT, filter.getLabel(),
                    Global.getSettings().getSprite(MapFilter.SPRITE_CATEGORY, filter.getSpriteKey()), filter.isEnabled());
            checkbox.setOnToggle(filter::setEnabled);
            checkbox.addTooltip(TooltipLocation.ABOVE, TOOLTIP_WIDTH, tooltip -> addTooltipText(filter, tooltip));
            checkboxes.add(checkbox);
            widestContent = Math.max(widestContent, checkbox.getContentWidth());
        }
        minButtonWidth = Math.min(BUTTON_WIDTH, (float) Math.ceil(widestContent + MIN_SIDE_PAD * 2f));
        layout(BUTTON_WIDTH);
    }

    private void layout(float width) {
        buttonWidth = width;
        float x = 0f;
        for (FilterCheckbox checkbox : checkboxes) {
            checkbox.getPosition().setSize(width, BUTTON_HEIGHT);
            checkbox.getPosition().inTL(x, 0f);
            x += width + PAD;
        }
        getPosition().setSize(x - PAD, BUTTON_HEIGHT);
        getPosition().inBR(rightOffset, 0f);
    }

    /** On narrow screens (or with mods adding to the filter row) the buttons shrink so they don't overlap the row. */
    private void fitNextToFilterRow() {
        float rowRight = -Float.MAX_VALUE;
        for (UIComponentAPI child : filterRow.getChildrenCopy2()) {
            PositionAPI p = child.getPosition();
            if (p.getWidth() > 0f) rowRight = Math.max(rowRight, p.getX() + p.getWidth());
        }
        if (rowRight == -Float.MAX_VALUE) return;

        PositionAPI s = screen.getPosition();
        float available = s.getX() + s.getWidth() - rightOffset - (rowRight + ROW_GAP);
        float width = (available - PAD * (checkboxes.size() - 1)) / checkboxes.size();
        width = (float) Math.floor(Math.max(minButtonWidth, Math.min(BUTTON_WIDTH, width)));
        if (width != buttonWidth) layout(width);
    }

    public MapIntelIcons getIcons() {
        return icons;
    }

    /** The bar of the core map whose {@code renderStuff} is running, or null. Set by SectorMapWidgetPatch. */
    public static SectorMapFilterBar getRendering() {
        return rendering.get();
    }

    public static void setRendering(SectorMapFilterBar bar) {
        rendering = new WeakReference<>(bar);
    }

    /** True if the map screen has the bar, which only the core UI's map tab gets. */
    public static boolean isOnScreen(UIPanelAPI screen) {
        return find(screen) != null;
    }

    public static SectorMapFilterBar find(UIPanelAPI screen) {
        for (UIComponentAPI child : screen.getChildrenCopy2()) {
            if (child instanceof CustomPanelAPI custom && custom.getPlugin() instanceof SectorMapFilterBar bar) return bar;
        }
        return null;
    }

    /**
     * A map opened from intel or the colony list has a "Go back" button in the screen's bottom right corner;
     * the bar then goes to its left. Matched by prefix, since the button's shortcut key can be appended to its text.
     */
    private static float findGoBackWidth(UIPanelAPI screen) {
        for (UIComponentAPI child : screen.getChildrenCopy2()) {
            if (child instanceof ButtonAPI button && button.getText() != null && button.getText().startsWith("Go back")) {
                return button.getPosition().getWidth() + PAD;
            }
        }
        return 0f;
    }

    @Override
    protected void advanceImpl(float amount) {
        fitNextToFilterRow();

        // The icons are placed around star systems' hyperspace locations, so they only make sense in hyperspace.
        Object location = getMapLocation.call();
        boolean hyperspace = location instanceof LocationAPI && ((LocationAPI) location).isHyperspace();
        Set<MapFilter> shown = EnumSet.noneOf(MapFilter.class);
        if (hyperspace) {
            for (MapFilter filter : MapFilter.values()) {
                if (filter.isEnabled()) shown.add(filter);
            }
        }
        icons.setShownFilters(shown);
    }

    private static void addTooltipText(MapFilter filter, TooltipMakerAPI tooltip) {
        switch (filter) {
            case IMPORTANT:
                tooltip.addPara("Show important intel markers.", 0f);
                break;
            case BOUNTIES:
                tooltip.addPara("Show bounties.", 0f);
                break;
            case GATES:
                tooltip.addPara("Show discovered gates.", 0f);
                break;
            case BEACONS:
                tooltip.addPara("Show discovered warning beacons.", 0f);
                break;
            case COLONY_STRUCTURES:
                tooltip.addPara("Show the location of discovered structures with colony benefits and their ranges.", 0f);
                break;
            case DEBUG_ROUTES:
                tooltip.addPara("Debug: route manager routes. Yellow: the route Wayfarer works out for the current leg. "
                        + "Yellow dot: abstract fleet's position on it, used by the spawn check. Coloured dot: spawned "
                        + "fleet, green line to where it steers. "
                        + "White ring: spawn range. Red rings: despawn range, the inner one for fleets the player "
                        + "hasn't looked at in 60 days (nearly all), the faint outer one for the rest.", 0f);
                tooltip.addPara("Navigation patch: %s. Spawn placement patch: %s.", 10f, Misc.getHighlightColor(),
                        PatchLib.isPatchEnabled(FleetNavigationPatch.class) ? "on" : "off",
                        PatchLib.isPatchEnabled(RouteSpawnPlacementPatch.class) ? "on" : "off");
                break;
        }
    }
}
