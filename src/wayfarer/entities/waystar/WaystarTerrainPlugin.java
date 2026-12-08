package wayfarer.entities.waystar;

import java.awt.Color;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CampaignTerrainAPI;
import com.fs.starfarer.api.campaign.CustomCampaignEntityAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.combat.MutableStat;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.intel.events.ht.HyperspaceTopographyEventIntel;
import com.fs.starfarer.api.impl.campaign.terrain.BaseTerrain;
import com.fs.starfarer.api.impl.campaign.velfield.SlipstreamTerrainPlugin2;
import com.fs.starfarer.api.loading.Description;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * The gameplay side of waystars: one terrain per location covers the coronas of all its waystars. A corona charges the
 * hyperspace fuel efficiency and maneuverability (by the same amount) of every fleet in it, which then wear off with
 * distance traveled through hyperspace outside slipstreams. The visuals are drawn by {@link WaystarEntityPlugin}. No AI
 * flags, so fleets don't avoid it.
 *
 * While the efficiency is above 0, the player fleet counts as inside the terrain, so the bottom bar keeps showing it.
 *
 * Also holds the shared waystar constants and {@link #spawn}.
 */
public class WaystarTerrainPlugin extends BaseTerrain {

    public static final String ENTITY_TYPE = "wayfarer_waystar";
    public static final String TERRAIN_ID = "wayfarer_waystar";

    public static final Color TEXT_COLOR = new Color(165, 150, 255);

    public static final float MIN_RADIUS = 150f;
    public static final float MAX_RADIUS = 250f;
    /** Outer corona radius as a multiple of the waystar's radius. */
    public static final float CORONA_RADIUS_MULT = 3f;

    public static final String MOD_ID = "wayfarer_waystar";
    public static final String EFFICIENCY_KEY = "$wayfarer_waystarFuelEfficiency";

    public static final float BASE_MAX_EFFICIENCY = 0.2f;
    /** With the Hyperspace Topography event's Hyperfield Optimization stage. */
    public static final float OPTIMIZED_MAX_EFFICIENCY = 0.25f;
    public static final float CHARGE_PER_DAY = 0.2f;
    public static final float LOSS_PER_LIGHT_YEAR = 0.01f;

    /** The waystar whose corona a fleet was last in, for the visuals. */
    private static class Charge {
        SectorEntityToken waystar;
        float siphonTimeLeft;
        float inCoronaTimeLeft;
    }

    private transient List<SectorEntityToken> waystars;
    private transient Map<CampaignFleetAPI, Charge> charges;
    private transient List<SlipstreamTerrainPlugin2> slipstreams;

    public static boolean isWaystar(SectorEntityToken entity) {
        return entity != null && ENTITY_TYPE.equals(entity.getCustomEntityType());
    }

    public static float getCoronaRadius(SectorEntityToken waystar) {
        return waystar.getRadius() * CORONA_RADIUS_MULT;
    }

    /** Adds a waystar, and the location's waystar terrain if it doesn't have one yet. */
    public static CustomCampaignEntityAPI spawn(LocationAPI location, float x, float y, Random random) {
        float radius = MIN_RADIUS + (MAX_RADIUS - MIN_RADIUS) * random.nextFloat();
        CustomCampaignEntityAPI waystar = location.addCustomEntity(null, null, ENTITY_TYPE, Factions.NEUTRAL,
                radius, radius * 2f, radius * 2f, null);
        waystar.setFixedLocation(x, y);
        WaystarTerrainPlugin terrain = get(location);
        if (terrain == null) {
            location.addTerrain(TERRAIN_ID, null);
        } else {
            terrain.waystars = null;
        }
        return waystar;
    }

    public static WaystarTerrainPlugin get(LocationAPI location) {
        for (CampaignTerrainAPI terrain : location.getTerrainCopy()) {
            if (terrain.getPlugin() instanceof WaystarTerrainPlugin plugin) return plugin;
        }
        return null;
    }

    public static float getEfficiency(CampaignFleetAPI fleet) {
        return fleet.getMemoryWithoutUpdate().getFloat(EFFICIENCY_KEY);
    }

    public static float getMaxEfficiency() {
        HyperspaceTopographyEventIntel intel = HyperspaceTopographyEventIntel.get();
        if (intel != null && intel.isStageActive(HyperspaceTopographyEventIntel.Stage.HYPERFIELD_OPTIMIZATION)) {
            return OPTIMIZED_MAX_EFFICIENCY;
        }
        return BASE_MAX_EFFICIENCY;
    }

    public List<SectorEntityToken> getWaystars() {
        if (waystars == null) {
            waystars = new ArrayList<SectorEntityToken>();
            for (CustomCampaignEntityAPI curr : entity.getContainingLocation().getCustomEntities()) {
                if (isWaystar(curr)) waystars.add(curr);
            }
        }
        return waystars;
    }

    /** Fleets that were in a corona just now, for the visuals. */
    public Set<CampaignFleetAPI> getFleetsInCoronas() {
        return getCharges().keySet();
    }

    /** What the given waystar is doing to the fleet right now. */
    public WaystarSiphonParticles.Mode getSiphonMode(SectorEntityToken waystar, CampaignFleetAPI fleet) {
        Charge charge = getCharges().get(fleet);
        if (charge == null || charge.waystar != waystar) return WaystarSiphonParticles.Mode.NONE;
        if (charge.siphonTimeLeft > 0f) return WaystarSiphonParticles.Mode.CHARGING;
        if (charge.inCoronaTimeLeft > 0f) return WaystarSiphonParticles.Mode.FULL;
        return WaystarSiphonParticles.Mode.NONE;
    }

    private Map<CampaignFleetAPI, Charge> getCharges() {
        if (charges == null) charges = new LinkedHashMap<CampaignFleetAPI, Charge>();
        return charges;
    }

    /** The waystar whose corona reaches the circle, or null. */
    public SectorEntityToken getWaystarAt(Vector2f point, float radius) {
        for (SectorEntityToken curr : getWaystars()) {
            float reach = getCoronaRadius(curr) + radius;
            if (Misc.getDistanceSq(point, curr.getLocation()) < reach * reach) return curr;
        }
        return null;
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (amount <= 0f) return;

        Iterator<Charge> iterator = getCharges().values().iterator();
        while (iterator.hasNext()) {
            Charge charge = iterator.next();
            charge.siphonTimeLeft -= amount;
            charge.inCoronaTimeLeft -= amount;
            if (charge.inCoronaTimeLeft <= 0f && charge.siphonTimeLeft <= 0f) iterator.remove();
        }

        float days = Global.getSector().getClock().convertToDays(amount);
        slipstreams = null;
        for (CampaignFleetAPI fleet : entity.getContainingLocation().getFleets()) {
            if (fleet.isStationMode()) continue;
            SectorEntityToken waystar = getWaystarAt(fleet.getLocation(), fleet.getRadius());
            if (waystar != null) charge(fleet, waystar, days);

            float efficiency = getEfficiency(fleet);
            if (efficiency <= 0f) continue;
            // Travel inside slipstreams doesn't wear it off, the fuel reduction still applies there.
            if (isInsideSlipstream(fleet)) continue;
            float lightYears = fleet.getVelocity().length() * amount / Global.getSettings().getUnitsPerLightYear();
            setEfficiency(fleet, efficiency - lightYears * LOSS_PER_LIGHT_YEAR);
        }
    }

    /** Misc.isInsideSlipstream, without copying the terrain list for every fleet. */
    private boolean isInsideSlipstream(CampaignFleetAPI fleet) {
        if (slipstreams == null) {
            slipstreams = new ArrayList<SlipstreamTerrainPlugin2>();
            for (CampaignTerrainAPI terrain : entity.getContainingLocation().getTerrainCopy()) {
                if (terrain.getPlugin() instanceof SlipstreamTerrainPlugin2 plugin) slipstreams.add(plugin);
            }
        }
        for (SlipstreamTerrainPlugin2 slipstream : slipstreams) {
            if (slipstream.containsEntity(fleet)) return true;
        }
        return false;
    }

    /** Charged from advance, BaseTerrain's applyEffect isn't used. */
    @Override
    protected boolean shouldCheckFleetsToApplyEffect() {
        return false;
    }

    private void charge(CampaignFleetAPI fleet, SectorEntityToken waystar, float days) {
        Charge charge = getCharges().get(fleet);
        if (charge == null) {
            charge = new Charge();
            getCharges().put(fleet, charge);
        }
        charge.waystar = waystar;
        charge.inCoronaTimeLeft = 0.1f;

        float efficiency = getEfficiency(fleet);
        float max = getMaxEfficiency();
        // Travel inside the corona wears off a tiny bit every frame, which shouldn't count as siphoning.
        if (efficiency < max - 0.005f) charge.siphonTimeLeft = 0.1f;
        setEfficiency(fleet, Math.min(max, efficiency + CHARGE_PER_DAY * days));
    }

    public static void setEfficiency(CampaignFleetAPI fleet, float efficiency) {
        efficiency = Math.max(0f, efficiency);
        MutableStat fuel = fleet.getStats().getFuelUseHyperMult();
        MutableStat acceleration = fleet.getStats().getAccelerationMult();
        if (efficiency > 0f) {
            fleet.getMemoryWithoutUpdate().set(EFFICIENCY_KEY, efficiency);
            fuel.modifyMult(MOD_ID, 1f - efficiency, "Waystar siphon");
            acceleration.modifyMult(MOD_ID, 1f + efficiency, "Waystar siphon");
        } else {
            fleet.getMemoryWithoutUpdate().unset(EFFICIENCY_KEY);
            fuel.unmodify(MOD_ID);
            acceleration.unmodify(MOD_ID);
        }
    }

    @Override
    public boolean containsEntity(SectorEntityToken other) {
        if (other instanceof CampaignFleetAPI fleet && fleet.isPlayerFleet()) {
            return fleet.getContainingLocation() == entity.getContainingLocation()
                    && (getEfficiency(fleet) > 0f || containsPoint(fleet.getLocation(), fleet.getRadius()));
        }
        return super.containsEntity(other);
    }

    @Override
    public boolean containsPoint(Vector2f point, float radius) {
        return getWaystarAt(point, radius) != null;
    }

    /** Draws nothing, the waystars draw themselves. */
    @Override
    public EnumSet<CampaignEngineLayers> getActiveLayers() {
        return EnumSet.noneOf(CampaignEngineLayers.class);
    }

    /** Covers the whole sector, since the terrain sits at the center and the coronas are spread across it. */
    @Override
    public float getRenderRange() {
        return Global.getSettings().getFloat("sectorWidth") + Global.getSettings().getFloat("sectorHeight");
    }

    @Override
    public String getEffectCategory() {
        return "wayfarer_waystar";
    }

    @Override
    public boolean hasMapIcon() {
        return false;
    }

    @Override
    public boolean canPlayerHoldStationIn() {
        return false;
    }

    @Override
    public Color getNameColor() {
        return TEXT_COLOR;
    }

    @Override
    public String getTerrainName() {
        return "Waystar (" + getPercent(getEfficiency(Global.getSector().getPlayerFleet())) + ")";
    }

    @Override
    public String getNameForTooltip() {
        return "Waystar";
    }

    @Override
    public boolean hasTooltip() {
        return true;
    }

    public float getTooltipWidth() {
        return 375f;
    }

    @Override
    public boolean isTooltipExpandable() {
        return false;
    }

    @Override
    public void createTooltip(TooltipMakerAPI tooltip, boolean expanded) {
        float pad = 10f;
        Color h = Misc.getHighlightColor();

        tooltip.addTitle(getNameForTooltip(), TEXT_COLOR);
        tooltip.addPara(Global.getSettings().getDescription(getTerrainId(), Description.Type.TERRAIN).getText1(), pad);
        tooltip.addPara("The particles are known to interact uniquely with the drive fields emitted by ships, being pulled towards it by a yet unknown force. " +
                        "This creates a slight coating around the fleet, which due to the lessened friction reduces %s and increases %s by at most %s. ", pad, h,
                "fuel use", "fleet maneuverability", getPercent(getMaxEfficiency()));

        tooltip.addPara("This coating slowly decays by %s for each light-year traveled through hyperspace. It does not decay while coasting through slipstreams.", pad, h,
               getPercent(LOSS_PER_LIGHT_YEAR), "light-year");
    }

    private static String getPercent(float value) {
        return Math.round(value * 100f) + "%";
    }
}
