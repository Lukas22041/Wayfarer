package wayfarer.entities.waystar;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.listeners.DiscoverEntityPlugin;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.impl.campaign.BaseCustomEntityPlugin;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.intel.events.ht.HTScanFactor;
import com.fs.starfarer.api.impl.campaign.intel.events.ht.HyperspaceTopographyEventIntel;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * A waystar's visuals, discovery and sensor burst scan. The fuel efficiency and maneuverability effect is {@link WaystarTerrainPlugin}.
 *
 * The body is drawn by {@link WaystarBody}, the corona by {@link WaystarCorona}.
 */
public class WaystarEntityPlugin extends BaseCustomEntityPlugin {

    public static final String SCANNED_KEY = "$wayfarer_waystarScanned";
    public static final int SCAN_POINTS = 15;

    /** The distortion reaches a bit past the corona. */
    public static final float DISTORTION_RADIUS_MULT = WaystarTerrainPlugin.CORONA_RADIUS_MULT + 0.2f;

    public static final float DISCOVERY_FADE_IN_SECONDS = 1.5f;

    private transient WaystarBody body;
    private transient WaystarCorona corona;
    /** For every fleet charging here that is on screen, and the player fleet. */
    private transient Map<CampaignFleetAPI, WaystarSiphonParticles> siphons;
    private transient WaystarAmbientParticles ambient;
    private transient WaystarTerrainPlugin terrain;
    private transient WaystarDistortion distortion;
    private transient boolean burstHandled;
    /** 0 while undiscovered, rising to 1 after discovery. Below 0 until first advanced. */
    private transient float discoveryFade = -1f;

    @Override
    public void init(SectorEntityToken entity, Object pluginParams) {
        super.init(entity, pluginParams);
        // Discovered by WaystarEntityPlugin.checkDiscovery, never by the game's sensors.
        entity.setDiscoverable(true);
        entity.setSensorProfile(1f);
        entity.getDetectedRangeMod().modifyMult("wayfarer_waystar", 0f);
    }

    /**
     * Created on first use rather than in readResolve: the entity's radius is transient and only restored in the
     * entity's own readResolve, which runs after this plugin's when loading a save.
     */
    private void createVisuals() {
        body = new WaystarBody(entity.getRadius());
        corona = new WaystarCorona(entity.getRadius());
        siphons = new LinkedHashMap<CampaignFleetAPI, WaystarSiphonParticles>();
        ambient = new WaystarAmbientParticles();
        distortion = new WaystarDistortion();
    }

    @Override
    public void advance(float amount) {
        if (body == null) createVisuals();
        corona.advance(amount);
        // Waystars that were already discovered when the save loaded show at once.
        if (discoveryFade < 0f) discoveryFade = entity.isDiscoverable() ? 0f : 1f;

        if (!entity.isInCurrentLocation()) {
            siphons.clear();
            return;
        }
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();

        body.advance(amount);
        boolean near = Global.getSector().getViewport().isNearViewport(entity.getLocation(), getRenderRange());
        ambient.advance(amount, entity.getLocation(), entity.getRadius(), near);
        distortion.advance(amount);
        checkDiscovery();
        if (!entity.isDiscoverable()) discoveryFade = Math.min(1f, discoveryFade + amount / DISCOVERY_FADE_IN_SECONDS);
        checkSensorBurst(player);
        advanceSiphons(amount);
    }

    private void advanceSiphons(float amount) {
        WaystarTerrainPlugin terrain = getTerrain();
        if (terrain == null) return;
        for (CampaignFleetAPI fleet : terrain.getFleetsInCoronas()) {
            if (siphons.containsKey(fleet) || terrain.getSiphonMode(entity, fleet) == WaystarSiphonParticles.Mode.NONE) continue;
            if (!Global.getSector().getViewport().isNearViewport(fleet.getLocation(), fleet.getRadius() + 500f)) continue;
            siphons.put(fleet, new WaystarSiphonParticles());
        }

        Iterator<Map.Entry<CampaignFleetAPI, WaystarSiphonParticles>> iterator = siphons.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<CampaignFleetAPI, WaystarSiphonParticles> entry = iterator.next();
            WaystarSiphonParticles.Mode mode = terrain.getSiphonMode(entity, entry.getKey());
            entry.getValue().advance(amount, entity, entry.getKey(), mode);
            if (mode == WaystarSiphonParticles.Mode.NONE && entry.getValue().isEmpty()) iterator.remove();
        }
    }

    private WaystarTerrainPlugin getTerrain() {
        if (terrain == null) terrain = WaystarTerrainPlugin.get(entity.getContainingLocation());
        return terrain;
    }

    /**
     * Discovered once its noticeable visuals reach the screen. The faint outer hue is already on screen by then, so the
     * waystar fades in over DISCOVERY_FADE_IN_SECONDS instead of appearing at once.
     */
    private void checkDiscovery() {
        if (!entity.isDiscoverable()) return;
        float visibleRange = entity.getRadius() * WaystarBody.VISIBLE_RANGE_MULT;
        if (!Global.getSector().getViewport().isNearViewport(entity.getLocation(), visibleRange)) return;

        // As SensorContactIndicatorManager does for entities detected by sensors.
        DiscoverEntityPlugin discover = Global.getSector().getGenericPlugins().pickPlugin(DiscoverEntityPlugin.class, entity);
        if (discover != null) {
            discover.discoverEntity(entity);
        } else {
            entity.setDiscoverable(null);
            entity.setSensorProfile(null);
        }
    }

    private void checkSensorBurst(CampaignFleetAPI player) {
        if (player == null) return;
        // The burst flags are refreshed every frame until the burst ends, so react once per burst.
        boolean bursting = Global.getSector().getMemoryWithoutUpdate().getBoolean(MemFlags.GLOBAL_SENSOR_BURST_JUST_USED_IN_CURRENT_LOCATION)
                && player.getMemoryWithoutUpdate().getBoolean(MemFlags.JUST_DID_SENSOR_BURST);
        if (!bursting) {
            burstHandled = false;
            return;
        }
        if (burstHandled) return;
        float dist = Misc.getDistance(player.getLocation(), entity.getLocation());
        if (dist > WaystarTerrainPlugin.getCoronaRadius(entity) + player.getRadius()) return;

        burstHandled = true;
        if (entity.getMemoryWithoutUpdate().getBoolean(SCANNED_KEY)) {
            // Same message as HTFactorTracker.addMessage
            Global.getSector().getCampaignUI().getMessageDisplay().addMessage(
                    "Waystar already scanned, no new topographic data acquired", Misc.getNegativeHighlightColor());
            return;
        }
        entity.getMemoryWithoutUpdate().set(SCANNED_KEY, true);
        HyperspaceTopographyEventIntel.addFactorCreateIfNecessary(new HTScanFactor("Waystar scanned", SCAN_POINTS), null);
    }

    @Override
    public void render(CampaignEngineLayers layer, ViewportAPI viewport) {
        if (body == null) createVisuals();
        float fade = discoveryFade >= 0f ? discoveryFade : (entity.isDiscoverable() ? 0f : 1f);
        if (fade <= 0f) return;
        float alphaMult = viewport.getAlphaMult() * fade;
        float radius = entity.getRadius();
        Vector2f location = entity.getLocation();

        if (layer == CampaignEngineLayers.TERRAIN_7A) {
            body.renderWhirl(location.x, location.y, radius, alphaMult);
            corona.render(location.x, location.y, alphaMult);
            body.renderBody(location.x, location.y, radius, alphaMult);
            ambient.render(viewport, alphaMult);
        } else if (layer == CampaignEngineLayers.ABOVE) {
            // Above fleets, so passing fleets bend too.
            if (viewport.isNearViewport(location, radius * DISTORTION_RADIUS_MULT)) {
                distortion.render(viewport, location.x, location.y, radius, radius * DISTORTION_RADIUS_MULT, fade);
            }
            body.renderLight(location.x, location.y, radius, alphaMult);
            for (WaystarSiphonParticles siphon : siphons.values()) siphon.render(alphaMult);
        }
    }

    @Override
    public boolean hasCustomMapTooltip() {
        return true;
    }

    @Override
    public void createMapTooltip(TooltipMakerAPI tooltip, boolean expanded) {
        tooltip.addPara(entity.getName(), WaystarTerrainPlugin.TEXT_COLOR, 0f);
        tooltip.addPara("Passing through a waystars corona reduces your fleet's fuel use in hyperspace and increases its maneuverability by up to %s, "
                        + "wearing off by %s per light-year traveled outside of slipstreams.", 3f, Misc.getHighlightColor(),
                Math.round(WaystarTerrainPlugin.getMaxEfficiency() * 100f) + "%",
                Math.round(WaystarTerrainPlugin.LOSS_PER_LIGHT_YEAR * 100f) + "%");
    }

    @Override
    public float getRenderRange() {
        // The siphon particles reach the player fleet at the corona's edge, the light further.
        return entity.getRadius() * Math.max(DISTORTION_RADIUS_MULT, WaystarBody.LIGHT_RANGE_MULT) + 500f;
    }
}
