package wayfarer.entities.waystar;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.lwjgl.opengl.GL11;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ViewportAPI;

/**
 * Ripples running out from a waystar: strong ones every few seconds, and weaker ones in between at irregular
 * intervals. There is no limit and the intervals can be shorter than a ripple's lifetime, so several can overlap.
 * They bend what is already drawn (fleets included) as they pass.
 * Without shaders or framebuffer objects (plain GL 1.1): the screen square around the waystar is copied into a
 * texture and drawn back on a ring mesh whose texture coordinates are shifted around each ripple's front. Both edges
 * of the ring sample their own position, so it blends seamlessly into the untouched picture.
 */
public class WaystarDistortion {

    /** Per side. The copy never exceeds the screen, so this only matters above 4K. */
    private static final int MAX_TEXTURE_SIZE = 4096;
    private static final int RINGS = 32;
    private static final int SEGMENTS = 72;

    private static final float MIN_INTERVAL = 1.5f;
    private static final float MAX_INTERVAL = 3.5f;
    private static final float MIN_MINOR_INTERVAL = 0.25f;
    private static final float MAX_MINOR_INTERVAL = 1.9f;
    /** Seconds for a ripple to cross from the inner to the outer edge. */
    private static final float DURATION = 3.5f;
    /** Half-width of a ripple's front, as a fraction of the ring's width. */
    private static final float FRONT_WIDTH = 0.08f;
    /** Peak shift of the picture, in world units. */
    private static final float STRENGTH = 30f;
    private static final float MINOR_STRENGTH = 12f;
    /** How much a ripple's strength varies around it, so the fronts aren't perfect circles. */
    private static final float UNEVENNESS = 0.35f;

    private static int textureId = 0;
    private static int textureWidth = 0;
    private static int textureHeight = 0;

    private static class Ripple {
        final float strength;
        float age;
        float phase = (float) (Math.random() * Math.PI * 2.0);

        Ripple(float strength) {
            this.strength = strength;
        }
    }

    private final List<Ripple> ripples = new ArrayList<>();
    private float untilNext = (float) Math.random() * MAX_INTERVAL;
    private float untilNextMinor = (float) Math.random() * MAX_MINOR_INTERVAL;

    // Texture coordinate limits of the current copy. Near the screen edge, samples could reach outside it.
    private float maxU;
    private float maxV;
    private float strengthMult;

    public void advance(float amount) {
        Iterator<Ripple> iterator = ripples.iterator();
        while (iterator.hasNext()) {
            Ripple ripple = iterator.next();
            ripple.age += amount;
            if (ripple.age >= DURATION) iterator.remove();
        }

        untilNext -= amount;
        if (untilNext <= 0f) {
            ripples.add(new Ripple(STRENGTH));
            untilNext = MIN_INTERVAL + (float) Math.random() * (MAX_INTERVAL - MIN_INTERVAL);
        }

        untilNextMinor -= amount;
        if (untilNextMinor <= 0f) {
            ripples.add(new Ripple(MINOR_STRENGTH));
            untilNextMinor = MIN_MINOR_INTERVAL + (float) Math.random() * (MAX_MINOR_INTERVAL - MIN_MINOR_INTERVAL);
        }
    }

    /**
     * @param innerRadius inner edge of the effect, left unchanged.
     * @param radius      outer edge of the effect, left unchanged.
     * @param strengthMult multiplies how far the picture is shifted, for a waystar drawn at a different scale.
     */
    public void render(ViewportAPI viewport, float x, float y, float innerRadius, float radius, float strengthMult) {
        if (ripples.isEmpty()) return;
        this.strengthMult = strengthMult;

        float screenW = Global.getSettings().getScreenWidthPixels();
        float screenH = Global.getSettings().getScreenHeightPixels();
        float pixelsPerUnitX = screenW / viewport.getVisibleWidth();
        float pixelsPerUnitY = screenH / viewport.getVisibleHeight();

        float centerPx = (x - viewport.getLLX()) * pixelsPerUnitX;
        float centerPy = (y - viewport.getLLY()) * pixelsPerUnitY;
        int left = clamp((int) Math.floor(centerPx - radius * pixelsPerUnitX), (int) screenW);
        int right = clamp((int) Math.ceil(centerPx + radius * pixelsPerUnitX), (int) screenW);
        int bottom = clamp((int) Math.floor(centerPy - radius * pixelsPerUnitY), (int) screenH);
        int top = clamp((int) Math.ceil(centerPy + radius * pixelsPerUnitY), (int) screenH);
        int width = right - left;
        int height = top - bottom;
        if (width <= 0 || height <= 0) return;
        if (!ensureTexture(width, height)) return;

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, left, bottom, width, height);

        // The copy is opaque and the edges match the picture, so no blending is needed.
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1f, 1f, 1f, 1f);

        float uPerUnit = pixelsPerUnitX / textureWidth;
        float vPerUnit = pixelsPerUnitY / textureHeight;
        float u0 = (centerPx - left) / textureWidth;
        float v0 = (centerPy - bottom) / textureHeight;
        maxU = (width - 0.5f) / textureWidth;
        maxV = (height - 0.5f) / textureHeight;

        for (int ring = 0; ring < RINGS; ring++) {
            float r1 = innerRadius + (radius - innerRadius) * ring / RINGS;
            float r2 = innerRadius + (radius - innerRadius) * (ring + 1) / RINGS;
            GL11.glBegin(GL11.GL_QUAD_STRIP);
            for (int segment = 0; segment <= SEGMENTS; segment++) {
                float angle = (float) (Math.PI * 2.0 * segment / SEGMENTS);
                vertex(x, y, angle, r2, innerRadius, radius, u0, v0, uPerUnit, vPerUnit);
                vertex(x, y, angle, r1, innerRadius, radius, u0, v0, uPerUnit, vPerUnit);
            }
            GL11.glEnd();
        }

        GL11.glPopAttrib();
    }

    private void vertex(float x, float y, float angle, float r, float innerRadius, float radius,
                        float u0, float v0, float uPerUnit, float vPerUnit) {
        float width = radius - innerRadius;
        float progress = (r - innerRadius) / width;
        float edgeFade = (float) Math.sin(progress * Math.PI);

        float shift = 0f;
        for (Ripple ripple : ripples) {
            float rippleProgress = ripple.age / DURATION;
            float d = (progress - rippleProgress) / FRONT_WIDTH;
            if (Math.abs(d) > 3f) continue;
            float fade = Math.min(1f, rippleProgress / 0.1f) * (1f - rippleProgress);
            float uneven = 1f + UNEVENNESS * (float) Math.sin(angle * 3f + ripple.phase);
            // Pushes the picture outwards ahead of the front and inwards behind it.
            shift += ripple.strength * strengthMult * fade * uneven * d * (float) Math.exp(-d * d);
        }
        float sampleR = r - shift * edgeFade;

        float u = u0 + (float) Math.cos(angle) * sampleR * uPerUnit;
        float v = v0 + (float) Math.sin(angle) * sampleR * vPerUnit;
        GL11.glTexCoord2f(Math.max(0f, Math.min(maxU, u)), Math.max(0f, Math.min(maxV, v)));
        GL11.glVertex2f(x + (float) Math.cos(angle) * r, y + (float) Math.sin(angle) * r);
    }

    private static boolean ensureTexture(int width, int height) {
        if (width > MAX_TEXTURE_SIZE || height > MAX_TEXTURE_SIZE) return false;
        if (textureId != 0 && textureWidth >= width && textureHeight >= height) return true;

        // Power-of-two sides for older GPUs, each grown only as far as needed.
        int newWidth = Math.max(textureWidth, nextPowerOfTwo(width));
        int newHeight = Math.max(textureHeight, nextPowerOfTwo(height));

        // Bound inside a push/pop so the game's own texture binding is restored afterwards.
        GL11.glPushAttrib(GL11.GL_TEXTURE_BIT);
        if (textureId == 0) textureId = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_CLAMP);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_CLAMP);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB, newWidth, newHeight, 0, GL11.GL_RGB,
                GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GL11.glPopAttrib();

        textureWidth = newWidth;
        textureHeight = newHeight;
        return true;
    }

    private static int nextPowerOfTwo(int value) {
        int result = 256;
        while (result < value) result *= 2;
        return result;
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }
}
