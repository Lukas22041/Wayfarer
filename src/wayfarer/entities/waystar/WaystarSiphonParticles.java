package wayfarer.entities.waystar;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Motes pulled from a waystar's surface into a fleet. Each one steers towards the fleet with limited turning and a
 * speed that builds up over time, so they swing out in arcs and lag behind a moving fleet before catching up.
 *
 * Once the fleet is fully charged, fainter motes keep drifting over at a slower rate, aimed beside the fleet, so most
 * of them sweep past and fade out.
 */
public class WaystarSiphonParticles {

    public enum Mode {
        NONE,
        CHARGING,
        FULL,
    }

    private static final float SPAWN_PER_SECOND = 30f;
    private static final float FAINT_SPAWN_PER_SECOND = 10f;
    private static final float FAINT_TURN_RATE = 1.2f;
    private static final float FAINT_ALPHA = 0.4f;
    private static final float FAINT_MAX_AGE = 3f;
    /** Distance beside the fleet's edge that faint motes aim for. */
    private static final float FAINT_MIN_MISS = 40f;
    private static final float FAINT_MAX_MISS = 140f;
    private static final float SPREAD_DEGREES = 50f;
    private static final float LAUNCH_SPEED = 120f;
    private static final float SIDEWAYS_SPEED = 160f;
    private static final float BASE_SPEED = 220f;
    /** Added to the top speed every second, so motes always catch up with a moving fleet in the end. */
    private static final float SPEED_GAIN = 260f;
    /** How quickly the velocity turns towards the fleet, per second. */
    private static final float TURN_RATE = 1.8f;
    /** Extra turn rate added towards the fleet, so close motes home in instead of shooting past. */
    private static final float CLOSE_TURN_RATE = 12f;
    private static final float CLOSE_RANGE = 250f;
    private static final float MAX_AGE = 7f;
    /** Charging motes move slower than faint ones. */
    private static final float CHARGING_SPEED_MULT = 0.7f;
    private static final float FADE_IN = 0.2f;
    private static final float TRAIL_INTERVAL = 0.04f;
    private static final int TRAIL_LENGTH = 4;
    private static final Color START_COLOR = new Color(235, 230, 255);
    private static final Color CHARGING_START_COLOR = new Color(190, 175, 255);
    private static final Color END_COLOR = new Color(150, 125, 255);

    private static class Particle {
        final Vector2f location = new Vector2f();
        final Vector2f velocity = new Vector2f();
        final Vector2f[] trail = new Vector2f[TRAIL_LENGTH];
        float trailTimer;
        float age;
        float size;
        float fadeOut = 1f;
        boolean arriving;
        boolean faint;
        final Vector2f aimOffset = new Vector2f();
    }

    private final List<Particle> particles = new ArrayList<>();
    private float spawnProgress;
    private SpriteAPI sprite;

    public void advance(float amount, SectorEntityToken waystar, SectorEntityToken target, Mode mode) {
        Iterator<Particle> iterator = particles.iterator();
        while (iterator.hasNext()) {
            Particle particle = iterator.next();
            if (target == null || !update(particle, target, amount)) iterator.remove();
        }

        if (mode == Mode.NONE || target == null) {
            spawnProgress = 0f;
            return;
        }

        boolean faint = mode == Mode.FULL;
        spawnProgress += amount * (faint ? FAINT_SPAWN_PER_SECOND : SPAWN_PER_SECOND);
        while (spawnProgress >= 1f) {
            spawnProgress--;
            particles.add(createParticle(waystar, target, faint));
        }
    }

    private Particle createParticle(SectorEntityToken waystar, SectorEntityToken target, boolean faint) {
        float towardsTarget = Misc.getAngleInDegrees(waystar.getLocation(), target.getLocation());
        float offset = (float) (Math.random() - 0.5) * 2f;
        float angle = towardsTarget + offset * SPREAD_DEGREES;

        Particle particle = new Particle();
        Vector2f direction = Misc.getUnitVectorAtDegreeAngle(angle);
        particle.location.set(waystar.getLocation().x + direction.x * waystar.getRadius() * 0.95f,
                waystar.getLocation().y + direction.y * waystar.getRadius() * 0.95f);

        // Out of the surface, and sideways to the same side the mote left from, so the paths fan out into arcs.
        Vector2f sideways = Misc.getUnitVectorAtDegreeAngle(angle + 90f);
        float speedMult = faint ? 1f : CHARGING_SPEED_MULT;
        float launchSpeed = LAUNCH_SPEED * speedMult;
        float sidewaysSpeed = SIDEWAYS_SPEED * speedMult * (offset + (float) (Math.random() - 0.5) * 0.4f);
        particle.velocity.set(direction.x * launchSpeed + sideways.x * sidewaysSpeed,
                direction.y * launchSpeed + sideways.y * sidewaysSpeed);

        for (int i = 0; i < TRAIL_LENGTH; i++) particle.trail[i] = new Vector2f(particle.location);
        particle.faint = faint;
        if (faint) {
            particle.size = 5f + (float) Math.random() * 4f;
            particle.aimOffset.set(Misc.getUnitVectorAtDegreeAngle((float) Math.random() * 360f));
            particle.aimOffset.scale(target.getRadius() + FAINT_MIN_MISS + (float) Math.random() * (FAINT_MAX_MISS - FAINT_MIN_MISS));
        } else {
            particle.size = 10f + (float) Math.random() * 10f;
        }
        return particle;
    }

    /** @return false once the mote is gone. */
    private boolean update(Particle particle, SectorEntityToken target, float amount) {
        particle.age += amount;
        if (particle.age > (particle.faint ? FAINT_MAX_AGE : MAX_AGE)) particle.arriving = true;

        float distanceToFleet = Misc.getDistance(target.getLocation(), particle.location);
        if (distanceToFleet < target.getRadius() * 0.5f + 10f) particle.arriving = true;

        if (particle.arriving) {
            // Faint motes that missed fade out slowly instead of vanishing into the fleet.
            particle.fadeOut -= amount * (particle.faint ? 2f : 5f);
            if (particle.fadeOut <= 0f) return false;
        }

        Vector2f toAim = Vector2f.sub(target.getLocation(), particle.location, new Vector2f());
        Vector2f.add(toAim, particle.aimOffset, toAim);
        float distance = toAim.length();
        if (distance > 0f) {
            float speed = BASE_SPEED + SPEED_GAIN * particle.age;
            if (!particle.faint) speed *= CHARGING_SPEED_MULT;
            float turnRate = FAINT_TURN_RATE;
            if (!particle.faint) {
                float closeness = Math.max(0f, 1f - distance / CLOSE_RANGE);
                turnRate = TURN_RATE + CLOSE_TURN_RATE * closeness * closeness;
            }
            float turn = Math.min(1f, turnRate * amount);
            particle.velocity.x += (toAim.x / distance * speed - particle.velocity.x) * turn;
            particle.velocity.y += (toAim.y / distance * speed - particle.velocity.y) * turn;
        }
        particle.location.x += particle.velocity.x * amount;
        particle.location.y += particle.velocity.y * amount;

        particle.trailTimer += amount;
        if (particle.trailTimer >= TRAIL_INTERVAL) {
            particle.trailTimer = 0f;
            for (int i = TRAIL_LENGTH - 1; i > 0; i--) particle.trail[i].set(particle.trail[i - 1]);
            particle.trail[0].set(particle.location);
        }
        return true;
    }

    public boolean isEmpty() {
        return particles.isEmpty();
    }

    public void render(float alphaMult) {
        if (particles.isEmpty()) return;
        if (sprite == null) sprite = Global.getSettings().getSprite("systemMap", "radar_entity");

        sprite.setAdditiveBlend();
        for (Particle particle : particles) {
            float alpha = Math.min(1f, particle.age / FADE_IN) * particle.fadeOut;
            if (particle.faint) alpha *= FAINT_ALPHA;
            Color start = particle.faint ? START_COLOR : CHARGING_START_COLOR;
            Color color = Misc.interpolateColor(start, END_COLOR, Math.min(1f, particle.age / 1.5f));
            sprite.setColor(color);

            for (int i = TRAIL_LENGTH - 1; i >= 0; i--) {
                float copyMult = 1f - (i + 1) / (float) (TRAIL_LENGTH + 1);
                renderMote(particle.trail[i], particle.size * copyMult, alphaMult * alpha * copyMult * 0.6f);
            }
            renderMote(particle.location, particle.size, alphaMult * alpha * 0.8f);
        }
    }

    private void renderMote(Vector2f location, float size, float alpha) {
        sprite.setSize(size, size);
        sprite.setAlphaMult(alpha);
        sprite.renderAtCenter(location.x, location.y);
    }
}
