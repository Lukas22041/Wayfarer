package wayfarer.entities.waystar;

import java.awt.Color;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.campaign.terrain.AuroraRenderer;
import com.fs.starfarer.api.impl.campaign.terrain.AuroraRenderer.AuroraRendererDelegate;
import com.fs.starfarer.api.impl.campaign.terrain.RangeBlockerUtil;

/** A waystar's corona, drawn with vanilla's AuroraRenderer like a star corona, but without its terrain effects. */
public class WaystarCorona implements AuroraRendererDelegate {

    private static final Color COLOR = new Color(150, 130, 255, 35);

    private final AuroraRenderer renderer = new AuroraRenderer(this);
    private final SpriteAPI texture = Global.getSettings().getSprite("wayfarer_waystar", "corona");
    private final Vector2f center = new Vector2f();
    private final float innerRadius;
    private final float outerRadius;

    public WaystarCorona(float radius) {
        innerRadius = radius + 50f;
        outerRadius = radius * WaystarTerrainPlugin.CORONA_RADIUS_MULT;
    }

    public void advance(float amount) {
        renderer.advance(amount);
    }

    public void render(float x, float y, float alphaMult) {
        center.set(x, y);
        renderer.render(alphaMult);
    }

    @Override
    public float getAuroraInnerRadius() {
        return innerRadius;
    }

    @Override
    public float getAuroraOuterRadius() {
        return outerRadius;
    }

    @Override
    public Vector2f getAuroraCenterLoc() {
        return center;
    }

    @Override
    public Color getAuroraColorForAngle(float angle) {
        return COLOR;
    }

    @Override
    public float getAuroraAlphaMultForAngle(float angle) {
        return 1f;
    }

    @Override
    public float getAuroraShortenMult(float angle) {
        return 0.35f;
    }

    @Override
    public float getAuroraInnerOffsetMult(float angle) {
        return 0f;
    }

    @Override
    public float getAuroraThicknessMult(float angle) {
        return 1f;
    }

    @Override
    public float getAuroraThicknessFlat(float angle) {
        return 0f;
    }

    @Override
    public float getAuroraTexPerSegmentMult() {
        return 0.6f;
    }

    @Override
    public float getAuroraBandWidthInTexture() {
        return 256f;
    }

    @Override
    public SpriteAPI getAuroraTexture() {
        return texture;
    }

    @Override
    public RangeBlockerUtil getAuroraBlocker() {
        return null;
    }
}
