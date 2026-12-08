package wayfarer.ui;

import java.awt.Color;

import org.lwjgl.opengl.GL11;

/** GL drawing helpers. Each call sets its own GL state and re-enables GL_TEXTURE_2D afterwards. */
public final class RenderUtils {

    private RenderUtils() {
    }

    public static void fillRect(float x, float y, float w, float h, Color color, float alpha) {
        fillRect(x, y, w, h, color, alpha, false);
    }

    public static void fillRect(float x, float y, float w, float h, Color color, float alpha, boolean additive) {
        begin(color, alpha, additive);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(x, y);
        GL11.glVertex2f(x, y + h);
        GL11.glVertex2f(x + w, y + h);
        GL11.glVertex2f(x + w, y);
        GL11.glEnd();
        end();
    }

    /** Outline drawn inside the given bounds. */
    public static void drawRectOutline(float x, float y, float w, float h, float thickness, Color color, float alpha) {
        begin(color, alpha, false);
        GL11.glBegin(GL11.GL_QUADS);
        quad(x, y, w, thickness);
        quad(x, y + h - thickness, w, thickness);
        quad(x, y + thickness, thickness, h - thickness * 2f);
        quad(x + w - thickness, y + thickness, thickness, h - thickness * 2f);
        GL11.glEnd();
        end();
    }

    public static void drawCircle(float cx, float cy, float radius, float lineWidth, Color color, float alpha) {
        int segments = Math.max(32, Math.min(256, (int) (radius / 3f)));
        begin(color, alpha, false);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glLineWidth(lineWidth);
        GL11.glBegin(GL11.GL_LINE_LOOP);
        for (int i = 0; i < segments; i++) {
            double angle = Math.PI * 2.0 * i / segments;
            GL11.glVertex2f(cx + (float) Math.cos(angle) * radius, cy + (float) Math.sin(angle) * radius);
        }
        GL11.glEnd();
        GL11.glLineWidth(1f);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        end();
    }

    private static void quad(float x, float y, float w, float h) {
        GL11.glVertex2f(x, y);
        GL11.glVertex2f(x, y + h);
        GL11.glVertex2f(x + w, y + h);
        GL11.glVertex2f(x + w, y);
    }

    private static void begin(Color color, float alpha, boolean additive) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, additive ? GL11.GL_ONE : GL11.GL_ONE_MINUS_SRC_ALPHA);
        float a = color.getAlpha() / 255f * Math.max(0f, Math.min(1f, alpha));
        GL11.glColor4f(color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f, a);
    }

    private static void end() {
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }
}
