package wayfarer.map;

import java.awt.Color;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.campaign.procgen.Constellation;
import com.fs.starfarer.api.util.Misc;

import patchlib.api.ref.MethodRef;

/**
 * Intel icons on one map, shown through the map widget's own intel icon list, the one the intel tab's map uses.
 * An entry in several filters (an important gate) gets one icon.
 */
public class MapIntelIcons {

    private static final float BACKING_SIZE_MULT = 2.2f;
    private static final float BACKING_ALPHA = 0.6f;

    private final MethodRef addIntelData;
    private final MethodRef removeIntelData;
    private final MethodRef getIntelDataEntity;
    private final Map<IntelInfoPlugin, Icon> icons = new LinkedHashMap<>();
    private final Map<MapFilter, Set<IntelInfoPlugin>> filterIntel = new EnumMap<>(MapFilter.class);
    private final Set<IntelInfoPlugin> shown = new HashSet<>();
    private final Set<StarSystemAPI> targetedSystems = new HashSet<>();
    private final Set<Constellation> targetedConstellations = new HashSet<>();
    private Set<MapFilter> shownFilters = EnumSet.noneOf(MapFilter.class);
    private SpriteAPI backing;

    private record Icon(Object data, SectorEntityToken location) {
    }

    public MapIntelIcons(MethodRef addIntelData, MethodRef removeIntelData, MethodRef getIntelDataEntity) {
        this.addIntelData = addIntelData;
        this.removeIntelData = removeIntelData;
        this.getIntelDataEntity = getIntelDataEntity;
    }

    public void add(MapFilter filter, IntelInfoPlugin intel, SectorEntityToken location, Supplier<Object> createData) {
        icons.computeIfAbsent(intel, i -> new Icon(createData.get(), location));
        filterIntel.computeIfAbsent(filter, f -> new LinkedHashSet<>()).add(intel);
    }

    public void setShownFilters(Set<MapFilter> filters) {
        if (filters.equals(shownFilters)) return;
        shownFilters = EnumSet.noneOf(MapFilter.class);
        shownFilters.addAll(filters);

        Set<IntelInfoPlugin> wanted = new HashSet<>();
        for (MapFilter filter : filters) {
            wanted.addAll(filterIntel.getOrDefault(filter, Set.of()));
        }
        for (Map.Entry<IntelInfoPlugin, Icon> entry : icons.entrySet()) {
            IntelInfoPlugin intel = entry.getKey();
            boolean show = wanted.contains(intel);
            if (shown.contains(intel) == show) continue;
            if (show) {
                addIntelData.call(entry.getValue().data());
                shown.add(intel);
            } else {
                removeIntelData.call(entry.getValue().data());
                shown.remove(intel);
            }
        }
        updateTargets();
    }

    /** Same as EventsPanel collects the systems and constellations whose labels its map shows. */
    private void updateTargets() {
        targetedSystems.clear();
        targetedConstellations.clear();
        for (IntelInfoPlugin intel : shown) {
            SectorEntityToken location = icons.get(intel).location();
            if (Misc.isHyperspaceAnchor(location)) targetedSystems.add(Misc.getStarSystemForAnchor(location));
            if (location.getStarSystem() != null) {
                targetedSystems.add(location.getStarSystem());
            } else if (location.getCustomData().get("constellation") instanceof Constellation constellation) {
                targetedConstellations.add(constellation);
            }
        }
    }

    public boolean isTargeted(StarSystemAPI system) {
        return targetedSystems.contains(system);
    }

    public boolean isTargeted(Constellation constellation) {
        return targetedConstellations.contains(constellation);
    }

    public IntelInfoPlugin getShownIntel(SectorEntityToken entity) {
        for (IntelInfoPlugin intel : shown) {
            if (getIntelDataEntity.call(icons.get(intel).data()) == entity) return intel;
        }
        return null;
    }

    /** A soft dark disc under each shown icon, inside the map's GL transform. */
    public void renderBacking(float factor, float alphaMult) {
        if (shown.isEmpty()) return;
        if (backing == null) backing = Global.getSettings().getSprite("systemMap", "radar_entity");

        // Vanilla's intel icon size: 55 / zoom clamped to 16..40, where zoom = 0.0375 / factor.
        float iconSize = Math.max(16f, Math.min(40f, 55f * factor / 0.0375f));
        float size = iconSize * BACKING_SIZE_MULT;
        backing.setColor(Color.BLACK);
        backing.setSize(size, size);
        backing.setAlphaMult(alphaMult * BACKING_ALPHA);
        backing.setNormalBlend();
        for (IntelInfoPlugin intel : shown) {
            Object entity = getIntelDataEntity.call(icons.get(intel).data());
            if (!(entity instanceof SectorEntityToken token)) continue;
            backing.renderAtCenter(token.getLocation().x * factor, token.getLocation().y * factor);
        }
    }
}
