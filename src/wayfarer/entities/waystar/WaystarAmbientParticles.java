package wayfarer.entities.waystar;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Small motes of light drifting around a waystar, like the ambient particles in Random Assortment of Things' abyss
 * ({@code BiomeParticleManager}): each fades in, lives a few seconds and fades out, while wandering on curved paths by
 * picking a new turn rate every so often. Motes that drift out of the area die faster.
 *
 * Only simulated while the waystar is near the screen. When it comes back into view, a few seconds are simulated at
 * once so the motes are already spread out.
 */
public class WaystarAmbientParticles {

    /** Spawn area radius, as a multiple of the waystar's radius. */
    private static final float AREA_RADIUS_MULT = WaystarTerrainPlugin.CORONA_RADIUS_MULT * 1.4f;
    private static final float SPAWN_PER_SECOND = 7.5f;
    private static final float OUTSIDE_LIFETIME_MULT = 2.5f;
    private static final float PREWARM_SECONDS = 10f;

    private static final float MIN_SPEED = 75f;
    private static final float MAX_SPEED = 125f;
    /** Degrees per second. */
    private static final float MAX_TURN_RATE = 20f;
    private static final float MIN_ADJUST_INTERVAL = 0.5f;
    private static final float MAX_ADJUST_INTERVAL = 0.75f;

    private static final Color MIN_COLOR = new Color(130, 110, 255);
    private static final Color MAX_COLOR = new Color(185, 170, 255);

    private static class Particle {
        final Vector2f location = new Vector2f();
        final Vector2f velocity = new Vector2f();
        Color color;
        float alpha;
        float size;
        float fadeIn;
        float duration;
        float fadeOut;
        float maxFadeIn;
        float maxFadeOut;
        float turnRate;
        float untilAdjust;
        float level;
    }

    private final List<Particle> particles = new ArrayList<>();
    private final float spawnPerSecond;
    private float spawnProgress;
    private boolean active;
    private SpriteAPI sprite;

    public WaystarAmbientParticles() {
        this(1f);
    }

    /** @param spawnMult multiplies how many motes spawn. */
    public WaystarAmbientParticles(float spawnMult) {
        spawnPerSecond = SPAWN_PER_SECOND * spawnMult;
    }

    /** @param near whether the waystar is near the screen. */
    public void advance(float amount, Vector2f center, float radius, boolean near) {
        if (!near) {
            particles.clear();
            active = false;
            return;
        }
        if (!active) {
            active = true;
            for (float t = 0f; t < PREWARM_SECONDS; t += 0.1f) simulate(0.1f, center, radius);
        }
        simulate(amount, center, radius);
    }

    private void simulate(float amount, Vector2f center, float radius) {
        float areaRadius = radius * AREA_RADIUS_MULT;
        Iterator<Particle> iterator = particles.iterator();
        while (iterator.hasNext()) {
            Particle particle = iterator.next();
            float lifetimeMult = Misc.getDistance(particle.location, center) > areaRadius ? OUTSIDE_LIFETIME_MULT : 1f;

            if (particle.fadeIn > 0f) {
                particle.fadeIn -= amount;
                particle.level = 1f - Math.max(0f, particle.fadeIn) / particle.maxFadeIn;
            } else if (particle.duration > 0f) {
                particle.duration -= amount * lifetimeMult;
                particle.level = 1f;
            } else {
                particle.fadeOut -= amount * lifetimeMult;
                particle.level = Math.max(0f, particle.fadeOut) / particle.maxFadeOut;
                if (particle.fadeOut <= 0f) {
                    iterator.remove();
                    continue;
                }
            }

            particle.untilAdjust -= amount;
            if (particle.untilAdjust <= 0f) {
                particle.untilAdjust = random(MIN_ADJUST_INTERVAL, MAX_ADJUST_INTERVAL);
                particle.turnRate = random(-MAX_TURN_RATE, MAX_TURN_RATE);
            }
            rotate(particle.velocity, particle.turnRate * amount);
            particle.location.x += particle.velocity.x * amount;
            particle.location.y += particle.velocity.y * amount;
        }

        spawnProgress += amount * spawnPerSecond;
        while (spawnProgress >= 1f) {
            spawnProgress--;
            particles.add(createParticle(center, areaRadius));
        }
    }

    private Particle createParticle(Vector2f center, float areaRadius) {
        Particle particle = new Particle();
        // Uniform over the area.
        float distance = areaRadius * (float) Math.sqrt(Math.random());
        Vector2f offset = Misc.getUnitVectorAtDegreeAngle(random(0f, 360f));
        particle.location.set(center.x + offset.x * distance, center.y + offset.y * distance);
        particle.velocity.set(Misc.getUnitVectorAtDegreeAngle(random(0f, 360f)));
        particle.velocity.scale(random(MIN_SPEED, MAX_SPEED));

        particle.color = Misc.interpolateColor(MIN_COLOR, MAX_COLOR, (float) Math.random());
        particle.alpha = random(0.15f, 0.25f);
        particle.size = random(18f, 36f);
        particle.fadeIn = particle.maxFadeIn = random(1f, 3f);
        particle.duration = random(2f, 5f);
        particle.fadeOut = particle.maxFadeOut = random(1f, 3f);
        particle.turnRate = random(-5f, 5f);
        particle.untilAdjust = random(MIN_ADJUST_INTERVAL, MAX_ADJUST_INTERVAL);
        return particle;
    }

    /** @param viewport skips motes outside it, null to draw all. */
    public void render(ViewportAPI viewport, float alphaMult) {
        if (particles.isEmpty()) return;
        if (sprite == null) sprite = Global.getSettings().getSprite("wayfarer_waystar", "glow");

        sprite.setAdditiveBlend();
        for (Particle particle : particles) {
            if (viewport != null && !viewport.isNearViewport(particle.location, particle.size)) continue;
            // RAT draws its halo at half the particle's size.
            sprite.setSize(particle.size / 2f, particle.size / 2f);
            sprite.setColor(particle.color);
            sprite.setAlphaMult(particle.alpha * particle.level * alphaMult);
            sprite.renderAtCenter(particle.location.x, particle.location.y);
        }
    }

    private static void rotate(Vector2f vector, float degrees) {
        double radians = Math.toRadians(degrees);
        float cos = (float) Math.cos(radians);
        float sin = (float) Math.sin(radians);
        float x = vector.x * cos - vector.y * sin;
        vector.y = vector.x * sin + vector.y * cos;
        vector.x = x;
    }

    private static float random(float min, float max) {
        return min + (float) Math.random() * (max - min);
    }
}
