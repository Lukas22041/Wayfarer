package wayfarer.terrain;

import java.util.ArrayList;
import java.util.List;

import org.lwjgl.opengl.GL11;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.GameState;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.CampaignTerrainAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.impl.campaign.terrain.HyperspaceTerrainPlugin;

import wayfarer.ReflectionUtils;
import wayfarer.WayfarerSettings;
import wayfarer.entities.waystar.WaystarTerrainPlugin;
import wayfarer.navigation.HyperspaceNavGrid;

/**
 * Vanilla's HyperspaceTerrainPlugin, registered for the "hyperspace" terrain in data/campaign/terrain.json.
 *
 * The map and the radar draw the clouds merged into blocks of MAP_SAMPLES x MAP_SAMPLES tiles (vanilla 10 x 10).
 * The clouds use upscaled textures unless disabled in the LunaLib settings.
 *
 * renderOnRadar is a copy of HyperspaceTerrainPlugin's, and writeReplace merges HyperspaceTerrainPlugin's and
 * BaseTiledTerrain's (0.98.5a-RC9), changes are marked with "Wayfarer:". Re-sync them with vanilla after game updates.
 */
public class WayfarerHyperspaceTerrainPlugin extends HyperspaceTerrainPlugin {

    public static final int MAP_SAMPLES = 8;

    private static final String VANILLA_TEXTURE_KEY = "deep_hyperspace";
    private static final String UPSCALED_TEXTURE_CATEGORY = "wayfarer_terrain";

    private static final ReflectionUtils.ReflectedField CURR_LAYER =
            ReflectionUtils.getField(HyperspaceTerrainPlugin.class, "currLayer", CampaignEngineLayers.class);

    private transient HyperspaceNavGrid navGrid;
    private transient WaystarTerrainPlugin waystarTerrain;
    private transient float waystarLookupTimer;

    public static WayfarerHyperspaceTerrainPlugin get() {
        for (CampaignTerrainAPI terrain : Global.getSector().getHyperspace().getTerrainCopy()) {
            if (terrain.getPlugin() instanceof WayfarerHyperspaceTerrainPlugin plugin) return plugin;
        }
        return null;
    }

    /** Null until the tiles exist. */
    public HyperspaceNavGrid getNavGrid() {
        if (navGrid == null && tiles != null) navGrid = new HyperspaceNavGrid(this, entity.getLocation());
        return navGrid;
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (amount <= 0f || getNavGrid() == null) return;
        navGrid.advance(amount);
        updateNavGridWaystars(amount);
    }

    /** Waystars only get added, so a changed count means the grid's waystar discount is out of date. */
    private void updateNavGridWaystars(float amount) {
        if (waystarTerrain == null) {
            waystarLookupTimer -= amount;
            if (waystarLookupTimer > 0f) return;
            waystarLookupTimer = 10f;
            waystarTerrain = WaystarTerrainPlugin.get(entity.getContainingLocation());
            if (waystarTerrain == null) return;
        }
        List<SectorEntityToken> waystars = waystarTerrain.getWaystars();
        if (waystars.size() == navGrid.getWaystarCount()) return;
        List<Vector2f> centers = new ArrayList<Vector2f>();
        List<Float> coronaRadii = new ArrayList<Float>();
        for (SectorEntityToken waystar : waystars) {
            centers.add(waystar.getLocation());
            coronaRadii.add(WaystarTerrainPlugin.getCoronaRadius(waystar));
        }
        navGrid.setWaystars(centers, coronaRadii);
    }

    /**
     * Vanilla's writeReplace methods are package-private, so XStream ignores them for a subclass in another package
     * and the save loses the tiles (only savedTiles is saved, tiles is transient). readResolve is protected and works.
     */
    protected Object writeReplace() {
        // Wayfarer: BaseTiledTerrain.writeReplace, which returns this
        params.tiles = null;
        savedTiles = encodeTiles(tiles);
        WayfarerHyperspaceTerrainPlugin copy = this;

        clearCellsNotNearPlayer(copy);

        copy.savedActiveCells = new ArrayList<CellStateTracker>();
        for (int i = 0; i < copy.activeCells.length; i++) {
            for (int j = 0; j < copy.activeCells[0].length; j++) {
                CellStateTracker curr = copy.activeCells[i][j];
                if (curr != null && isTileVisible(i, j)) {
                    copy.savedActiveCells.add(curr);
                }
            }
        }
        return copy;
    }

    /** Also called by vanilla's init(). */
    @Override
    protected Object readResolve() {
        Object result = super.readResolve();
        applyTextures();
        return result;
    }

    /**
     * Swaps the cloud and glow textures for Wayfarer's upscaled ones (settings.json, category wayfarer_terrain) when
     * the setting is on, or back to the ones vanilla's readResolve loads. Only for vanilla's deep_hyperspace texture.
     */
    public void applyTextures() {
        boolean upscaled = WayfarerSettings.upscaledHyperspace && VANILLA_TEXTURE_KEY.equals(params.key);
        String category = upscaled ? UPSCALED_TEXTURE_CATEGORY : params.cat;
        texture = Global.getSettings().getSprite(category, params.key);
        flickerTexture = Global.getSettings().getSprite(category, params.key + "_glow");
    }

    /** Applies the texture setting to the sector's hyperspace, if a campaign is running. */
    public static void applyTexturesToSector() {
        if (Global.getCurrentState() != GameState.CAMPAIGN) return;
        for (CampaignTerrainAPI terrain : Global.getSector().getHyperspace().getTerrainCopy()) {
            if (terrain.getPlugin() instanceof WayfarerHyperspaceTerrainPlugin plugin) plugin.applyTextures();
        }
    }

    @Override
    public int getNumMapSamples() {
        return MAP_SAMPLES;
    }

    @Override
    public void renderOnRadar(Vector2f radarCenter, float factor, float alphaMult) {
        CURR_LAYER.set(this, null); // Wayfarer: private in vanilla, currLayer = null

        float radius = Global.getSettings().getFloat("campaignRadarRadius") + 2000;

        GL11.glPushMatrix();
        GL11.glTranslatef(-radarCenter.x * factor, -radarCenter.y * factor, 0);

        preMapRender(alphaMult);

        int samples = MAP_SAMPLES; // Wayfarer: vanilla 10

        float x = this.entity.getLocation().x;
        float y = this.entity.getLocation().y;
        float size = getTileSize();
        float renderSize = getTileRenderSize();

        float w = tiles.length * size;
        float h = tiles[0].length * size;
        x -= w/2f;
        y -= h/2f;
        float extra = (renderSize - size) / 2f + 100f;

        float llx = radarCenter.x - radius;
        float lly = radarCenter.y - radius;
        float vw = radius * 2f;
        float vh = radius * 2f;

        if (llx > x + w + extra) {
            GL11.glPopMatrix();
            return;
        }
        if (lly > y + h + extra) {
            GL11.glPopMatrix();
            return;
        }
        if (llx + vw + extra < x) {
            GL11.glPopMatrix();
            return;
        }
        if (lly + vh + extra < y) {
            GL11.glPopMatrix();
            return;
        }

        float xStart = (int)((llx - x - extra) / size);
        if (xStart < 0) xStart = 0;
        float yStart = (int)((lly - y - extra) / size);
        if (yStart < 0) yStart = 0;

        float xEnd = (int)((llx + vw - x + extra) / size) + 1;
        if (xEnd >= tiles.length) xEnd = tiles.length - 1;
        float yEnd = (int)((lly + vh - y + extra) / size) + 1;
        if (yEnd >= tiles.length) yEnd = tiles[0].length - 1;

        xStart = (int) Math.floor(xStart / samples) * samples;
        xEnd = (int) Math.floor(xEnd / samples) * samples;
        yStart = (int) Math.ceil(yStart / samples) * samples;
        yEnd = (int) Math.ceil(yEnd / samples) * samples;

        mapTexture.bindTexture();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        renderSubArea(xStart, xEnd, yStart, yEnd, factor, samples, alphaMult);

        GL11.glPopMatrix();
    }
}
