package wayfarer.entities.waystar.combat;

import java.util.EnumSet;

import org.lwjgl.opengl.GL11;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseCombatLayeredRenderingPlugin;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatEngineLayers;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.util.Misc;

import wayfarer.entities.waystar.WaystarAmbientParticles;
import wayfarer.entities.waystar.WaystarBody;
import wayfarer.entities.waystar.WaystarCorona;
import wayfarer.entities.waystar.WaystarDistortion;
import wayfarer.entities.waystar.WaystarEntityPlugin;

/**
 * A waystar in the battle's background, drawn with the campaign's parts in campaign units and scaled down onto the
 * screen. Placed like the game's background planets ({@code CombatEngine.renderBG}): offset from the screen's center
 * and shifted against the camera's position on the map by up to half the background size. Like vanilla's closest
 * planet, both its size and that shift shrink with distance. Unlike vanilla's background, zoom still changes its size a
 * little ({@link #ZOOM_IMPACT}). The offset points towards the waystar, further out the further away it is.
 *
 * Everything is drawn below planets, so the distortion bends only the background and the waystar itself.
 */
public class WaystarCombatRenderer extends BaseCombatLayeredRenderingPlugin {

    /** Screen pixels per campaign unit, at the closest distance. */
    private static final float SCALE = 0.6f;
    /** Screen pixels from the screen's center at the furthest distance. */
    private static final float MAX_OFFSET = 600f;
    /** Vanilla's background size for its closest planet, in screen pixels (BattleCreationPluginImpl.addClosestPlanet). */
    private static final float BACKGROUND_SIZE = 2048f;
    /**
     * How much zoom changes its size on screen, from 0 (not at all, like vanilla's background) to 1 (like ships):
     * 0.3 makes it about 23% bigger zoomed in all the way and 19% smaller zoomed out all the way.
     */
    private static final float ZOOM_IMPACT = 0.15f;
    private static final float PARTICLE_MULT = 0.75f;
    /** The parts are drawn around the origin, then moved into place. */
    private static final Vector2f CENTER = new Vector2f();

    private final float radius;
    private final float scale;
    private final float parallax;
    private final Vector2f offset;

    private final WaystarBody body;
    private final WaystarCorona corona;
    private final WaystarAmbientParticles ambient = new WaystarAmbientParticles(PARTICLE_MULT);
    private final WaystarDistortion distortion = new WaystarDistortion();

    /**
     * @param radius the waystar's radius in the campaign.
     * @param angle  direction from the player fleet to the waystar.
     * @param level  distance from the player fleet, 0 at the center to 1 at the edge of the range.
     */
    public WaystarCombatRenderer(float radius, float angle, float level) {
        this.radius = radius;
        // Vanilla's distance factor for its closest planet.
        float distanceFactor = 1f - 0.65f * level;
        scale = SCALE * distanceFactor;
        parallax = BACKGROUND_SIZE / 2f * distanceFactor;
        offset = Misc.getUnitVectorAtDegreeAngle(angle);
        offset.scale(MAX_OFFSET * level);
        body = new WaystarBody(radius);
        corona = new WaystarCorona(radius);
    }

    @Override
    public void advance(float amount) {
        body.advance(amount);
        corona.advance(amount);
        ambient.advance(amount, CENTER, radius, true);
        distortion.advance(amount);
    }

    @Override
    public EnumSet<CombatEngineLayers> getActiveLayers() {
        return EnumSet.of(CombatEngineLayers.BELOW_PLANETS);
    }

    @Override
    public float getRenderRadius() {
        // Follows the camera.
        return 1000000f;
    }

    @Override
    public void render(CombatEngineLayers layer, ViewportAPI viewport) {
        CombatEngineAPI engine = Global.getCombatEngine();
        // World units per screen pixel of the background.
        float viewMult = (float) Math.pow(viewport.getViewMult(), 1f - ZOOM_IMPACT);
        float centerX = viewport.getLLX() + viewport.getVisibleWidth() / 2f;
        float centerY = viewport.getLLY() + viewport.getVisibleHeight() / 2f;
        float parallaxX = -parallax * Math.max(-1f, Math.min(1f, centerX / (engine.getMapWidth() / 2f)));
        float parallaxY = -parallax * Math.max(-1f, Math.min(1f, centerY / (engine.getMapHeight() / 2f)));

        float x = centerX + (offset.x + parallaxX) * viewMult;
        float y = centerY + (offset.y + parallaxY) * viewMult;
        float worldScale = scale * viewMult;
        float alphaMult = viewport.getAlphaMult();

        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 0f);
        GL11.glScalef(worldScale, worldScale, 1f);
        body.renderWhirl(0f, 0f, radius, alphaMult);
        corona.render(0f, 0f, alphaMult);
        body.renderBody(0f, 0f, radius, alphaMult);
        ambient.render(null, alphaMult);
        GL11.glPopMatrix();

        distortion.render(viewport, x, y, radius * worldScale,
                radius * WaystarEntityPlugin.DISTORTION_RADIUS_MULT * worldScale, worldScale);

        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 0f);
        GL11.glScalef(worldScale, worldScale, 1f);
        body.renderLight(0f, 0f, radius, alphaMult);
        GL11.glPopMatrix();
    }
}
