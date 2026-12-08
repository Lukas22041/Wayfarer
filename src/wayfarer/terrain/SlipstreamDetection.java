package wayfarer.terrain;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CampaignTerrainAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import com.fs.starfarer.api.combat.StatBonus;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.campaign.intel.misc.CommSnifferIntel;
import com.fs.starfarer.api.impl.campaign.velfield.SlipstreamTerrainPlugin2;
import com.fs.starfarer.api.impl.campaign.velfield.SlipstreamTerrainPlugin2.SlipstreamSegment;
import com.fs.starfarer.api.util.IntervalUtil;

/**
 * Discovers slipstream segments around the player fleet, on top of vanilla's radar reveal (campaignRadarRadius, 3 ly),
 * and multiplies the slipstream detection range of player colonies and of colonies in systems with a comm sniffer.
 */
public class SlipstreamDetection implements EveryFrameScript, EconomyTickListener {

    public static final float PLAYER_DETECTION_RANGE_LY = 5f;
    public static final float COLONY_DETECTION_RANGE_MULT = 1.5f;
    public static final String COLONY_MOD_ID = "wayfarer_slipstreamDetection";
    public static final float COMM_SNIFFER_DETECTION_RANGE_MULT = 0.7f;
    public static final String COMM_SNIFFER_MOD_ID = "wayfarer_commSnifferSlipstreamDetection";

    private final IntervalUtil interval = new IntervalUtil(0.1f, 0.1f);

    public static void register() {
        SlipstreamDetection detection = new SlipstreamDetection();
        Global.getSector().addTransientScript(detection);
        Global.getSector().getListenerManager().addListener(detection, true);
        detection.applyColonyModifiers();
    }

    @Override
    public void advance(float amount) {
        interval.advance(Global.getSector().getClock().convertToDays(amount));
        if (!interval.intervalElapsed()) return;

        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player == null || !player.isInHyperspace()) return;

        float range = PLAYER_DETECTION_RANGE_LY * Global.getSettings().getUnitsPerLightYear();
        for (CampaignTerrainAPI terrain : Global.getSector().getHyperspace().getTerrainCopy()) {
            if (!(terrain.getPlugin() instanceof SlipstreamTerrainPlugin2 stream)) continue;
            stream.recomputeIfNeeded();
            for (SlipstreamSegment segment : stream.getSegmentsNear(player.getLocation(), range)) {
                segment.discovered = true;
            }
        }
    }

    /**
     * Colonies in a system with a comm sniffer detect slipstreams for the player, see wayfarer.patches.slipstreams.
     * IntelDataAPI.getCommSnifferLocations() is no longer filled by vanilla, so this goes through the sniffer intel.
     */
    public static boolean hasCommSniffer(MarketAPI market) {
        LocationAPI location = market.getContainingLocation();
        if (location == null) return false;
        for (IntelInfoPlugin intel : Global.getSector().getIntelManager().getIntel(CommSnifferIntel.class)) {
            CommSnifferIntel sniffer = (CommSnifferIntel) intel;
            if (!sniffer.isEnding() && sniffer.getRelay().getContainingLocation() == location) return true;
        }
        return false;
    }

    /** Only the Hyperspace Topography event fills the stat, so the multipliers add nothing before its stage is reached. */
    private void applyColonyModifiers() {
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            StatBonus range = market.getStats().getDynamic().getMod(Stats.SLIPSTREAM_REVEAL_RANGE_LY_MOD);
            boolean playerOwned = market.isPlayerOwned();
            boolean sniffed = !playerOwned && hasCommSniffer(market);
            if (playerOwned || sniffed) {
                range.modifyMult(COLONY_MOD_ID, COLONY_DETECTION_RANGE_MULT, "Base modifier");
            } else {
                range.unmodifyMult(COLONY_MOD_ID);
            }
            if (sniffed) {
                range.modifyMult(COMM_SNIFFER_MOD_ID, COMM_SNIFFER_DETECTION_RANGE_MULT, "Comm sniffer");
            } else {
                range.unmodifyMult(COMM_SNIFFER_MOD_ID);
            }
        }
    }

    @Override
    public void reportEconomyTick(int iterIndex) {
        applyColonyModifiers();
    }

    @Override
    public void reportEconomyMonthEnd() {
    }

    @Override
    public boolean isDone() {
        return false;
    }

    @Override
    public boolean runWhilePaused() {
        return false;
    }
}
