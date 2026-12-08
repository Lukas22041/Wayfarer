package wayfarer.entities.waystar;

import java.awt.Color;

import org.lwjgl.opengl.GL11;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.campaign.DynamicRingBand;

/**
 * A waystar's body, drawn like Random Assortment of Things' photospheres: a soft-edged disc with a fluctuating ring
 * band over its edge, and RAT's light source halo above fleets, which tints fleets passing by and blends the disc into
 * the corona. Behind it, a faint whirl of slowly turning wormhole layers, like the Primordial Waters whirlwind. A wide
 * wash of purple tints the area around it.
 */
public class WaystarBody {

    private static final String CATEGORY = "wayfarer_waystar";

    private static final Color CENTER_COLOR = new Color(120, 100, 230);
    private static final Color BAND_COLOR = new Color(170, 150, 255, 100);
    private static final Color LIGHT_COLOR = new Color(150, 130, 255);

    /** The disc's texture is solid out to 45% of its size, then fades out. */
    private static final float CENTER_SIZE_MULT = 2.4f;
    /** Size as a multiple of the waystar's radius and alpha, from the inner layer out. */
    private static final float[] LIGHT_SIZES = {3.2f, 8f, 14f};
    private static final float[] LIGHT_ALPHAS = {0.3f, 0.2f, 0.1f};
    /** Blended normally rather than additively, so it shifts the colors around towards purple instead of brightening. */
    private static final Color HUE_COLOR = new Color(135, 95, 255);
    private static final float HUE_SIZE_MULT = 32f;
    private static final float HUE_ALPHA = 0.13f;
    /** How far the light reaches from the center, as a multiple of the waystar's radius. */
    public static final float LIGHT_RANGE_MULT = HUE_SIZE_MULT / 2f;
    /** How far it is noticeably visible: the outermost light layer. The hue beyond is faint. */
    public static final float VISIBLE_RANGE_MULT = LIGHT_SIZES[LIGHT_SIZES.length - 1] / 2f;

    /** Size as a multiple of the waystar's radius, degrees per second, color and alpha, from the back layer up. */
    private static final float[] WORMHOLE_SIZES = {6f, 4.5f, 3.2f};
    private static final float[] WORMHOLE_TURN_RATES = {1f, 3f, 6f};
    private static final Color[] WORMHOLE_COLORS = {
            new Color(120, 100, 255), new Color(150, 125, 255), new Color(170, 150, 255)};
    private static final float[] WORMHOLE_ALPHAS = {0.1f, 0.12f, 0.15f};

    private final DynamicRingBand band;
    private final SpriteAPI center;
    private final SpriteAPI glow;
    private final SpriteAPI wormhole;
    private final float[] wormholeAngles = new float[WORMHOLE_SIZES.length];

    public WaystarBody(float radius) {
        // The band parameters RAT's photospheres use.
        float circumference = radius * (float) Math.PI * 2f;
        float pixelsPerSegment = Math.max(3f, Math.min(10f, circumference / 50f));
        float bandWidth = radius * 1.25f;
        float innerRadius = radius * 0.7f - bandWidth * 0.05f;
        float fluctuation = Math.min(0.5f, radius * 0.005f);
        band = new DynamicRingBand(CATEGORY, "bands", 64f, 3, BAND_COLOR, bandWidth, pixelsPerSegment, innerRadius,
                10f, fluctuation, 100f, 10f, true);

        center = Global.getSettings().getSprite(CATEGORY, "center");
        glow = Global.getSettings().getSprite(CATEGORY, "glow");
        wormhole = Global.getSettings().getSprite(CATEGORY, "wormhole");
        for (int i = 0; i < wormholeAngles.length; i++) wormholeAngles[i] = (float) Math.random() * 360f;
    }

    public void advance(float amount) {
        band.advance(amount);
        for (int i = 0; i < wormholeAngles.length; i++) wormholeAngles[i] += WORMHOLE_TURN_RATES[i] * amount;
    }

    /** Below the corona. */
    public void renderWhirl(float x, float y, float radius, float alphaMult) {
        wormhole.setAdditiveBlend();
        for (int i = 0; i < WORMHOLE_SIZES.length; i++) {
            float size = radius * WORMHOLE_SIZES[i];
            wormhole.setSize(size, size);
            wormhole.setAngle(wormholeAngles[i]);
            wormhole.setColor(WORMHOLE_COLORS[i]);
            wormhole.setAlphaMult(WORMHOLE_ALPHAS[i] * alphaMult);
            wormhole.renderAtCenter(x, y);
        }
    }

    /** Above the corona, below fleets. */
    public void renderBody(float x, float y, float radius, float alphaMult) {
        float size = radius * CENTER_SIZE_MULT;
        center.setNormalBlend();
        center.setColor(CENTER_COLOR);
        center.setSize(size, size);
        center.setAlphaMult(alphaMult);
        center.renderAtCenter(x, y);

        // The band sets GL state directly.
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT);
        band.render(x, y, alphaMult);
        GL11.glPopAttrib();
    }

    /** Above fleets. */
    public void renderLight(float x, float y, float radius, float alphaMult) {
        float hueSize = radius * HUE_SIZE_MULT;
        glow.setNormalBlend();
        glow.setColor(HUE_COLOR);
        glow.setSize(hueSize, hueSize);
        glow.setAlphaMult(HUE_ALPHA * alphaMult);
        glow.renderAtCenter(x, y);

        glow.setAdditiveBlend();
        glow.setColor(LIGHT_COLOR);
        for (int i = 0; i < LIGHT_SIZES.length; i++) {
            float size = radius * LIGHT_SIZES[i];
            glow.setSize(size, size);
            glow.setAlphaMult(LIGHT_ALPHAS[i] * alphaMult);
            glow.renderAtCenter(x, y);
        }
    }
}
