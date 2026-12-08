package wayfarer.map;

import java.awt.Color;
import java.util.List;

import org.lwjgl.opengl.GL11;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.RouteData;
import com.fs.starfarer.api.impl.campaign.fleets.RouteManager.RouteSegment;

import wayfarer.navigation.FleetRoute;
import wayfarer.navigation.HyperspaceNavGrid;
import wayfarer.navigation.RouteSpawnCheck;
import wayfarer.terrain.WayfarerHyperspaceTerrainPlugin;

/**
 * Debug view behind the "Routes map filter" LunaLib setting: draws the route Wayfarer works out for every route manager route's current
 * hyperspace leg (blue where it keeps the straight line), plus where the route's fleet is. Independent of the
 * patches, so they can be toggled in PatchLib's menu for comparison.
 */
public final class RouteDebugRenderer {

    private static final Color ROUTE_COLOR = new Color(255, 210, 60);
    /** Legs where Wayfarer keeps vanilla's straight line. */
    private static final Color STRAIGHT_COLOR = new Color(80, 160, 255);
    private static final Color STEERING_COLOR = new Color(80, 255, 120);
    private static final Color RANGE_COLOR = Color.WHITE;
    private static final Color DESPAWN_COLOR = new Color(255, 110, 90);
    /** New legs worked out per frame, the rest follow over the next frames. */
    private static final int LEGS_PER_FRAME = 20;

    private RouteDebugRenderer() {
    }

    public static void render(float factor, float alphaMult) {
        WayfarerHyperspaceTerrainPlugin hyperspace = WayfarerHyperspaceTerrainPlugin.get();
        HyperspaceNavGrid grid = hyperspace != null ? hyperspace.getNavGrid() : null;
        if (grid == null) return;

        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);

        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player != null) {
            float unitsPerLY = Global.getSettings().getUnitsPerLightYear();
            Vector2f center = player.getLocationInHyperspace();
            circle(center, RouteManager.SPAWN_DIST_LY * unitsPerLY, factor, RANGE_COLOR, alphaMult * 0.5f);
            // Fleets the player hasn't looked at for 60+ days, nearly all of them, despawn past the close range.
            circle(center, RouteManager.DESPAWN_DIST_LY_CLOSE * unitsPerLY, factor, DESPAWN_COLOR, alphaMult * 0.5f);
            circle(center, RouteManager.DESPAWN_DIST_LY_FAR * unitsPerLY, factor, DESPAWN_COLOR, alphaMult * 0.2f);
        }

        int budget = LEGS_PER_FRAME;
        for (RouteData data : RouteManager.getInstance().getRoutes()) {
            RouteSegment segment = data.getCurrent();
            if (segment == null) continue;
            Vector2f[] ends = RouteSpawnCheck.getTransitLine(segment);
            if (ends == null) continue;
            // The same shared route the spawn check and placement use.
            if (!grid.isLegRouteKnown(ends[0], ends[1]) && budget-- <= 0) continue;
            FleetRoute route = grid.getLegRoute(ends[0], ends[1]);

            GL11.glLineWidth(1.5f);
            if (route != null) {
                polyline(route.getPoints(), factor, ROUTE_COLOR, alphaMult * 0.6f);
            } else {
                line(ends[0], ends[1], factor, STRAIGHT_COLOR, alphaMult * 0.6f);
            }

            CampaignFleetAPI fleet = data.getActiveFleet();
            if (fleet == null) {
                // The abstract fleet's position, as the spawn check sees it.
                Vector2f vanilla = data.getInterpolatedHyperLocation();
                if (route != null) {
                    dot(route.getPointAt(FleetRoute.project(vanilla, ends[0], ends[1])), factor, 2f, ROUTE_COLOR, alphaMult * 0.8f);
                } else {
                    dot(vanilla, factor, 2f, STRAIGHT_COLOR, alphaMult * 0.8f);
                }
            } else if (fleet.isInHyperspace()) {
                Vector2f location = fleet.getLocation();
                GL11.glLineWidth(1.5f);
                line(location, fleet.getMoveDestination(), factor, STEERING_COLOR, alphaMult * 0.8f);
                dot(location, factor, 4f, fleet.getFaction().getBaseUIColor(), alphaMult);
            }
        }

        GL11.glLineWidth(1f);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }

    private static void line(Vector2f from, Vector2f to, float factor, Color color, float alpha) {
        color(color, alpha);
        GL11.glBegin(GL11.GL_LINES);
        GL11.glVertex2f(from.x * factor, from.y * factor);
        GL11.glVertex2f(to.x * factor, to.y * factor);
        GL11.glEnd();
    }

    private static void polyline(List<Vector2f> points, float factor, Color color, float alpha) {
        color(color, alpha);
        GL11.glBegin(GL11.GL_LINE_STRIP);
        for (Vector2f point : points) GL11.glVertex2f(point.x * factor, point.y * factor);
        GL11.glEnd();
    }

    private static void dot(Vector2f at, float factor, float size, Color color, float alpha) {
        color(color, alpha);
        float x = at.x * factor;
        float y = at.y * factor;
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(x - size, y - size);
        GL11.glVertex2f(x - size, y + size);
        GL11.glVertex2f(x + size, y + size);
        GL11.glVertex2f(x + size, y - size);
        GL11.glEnd();
    }

    private static void circle(Vector2f center, float radius, float factor, Color color, float alpha) {
        color(color, alpha);
        GL11.glBegin(GL11.GL_LINE_LOOP);
        for (int i = 0; i < 128; i++) {
            double angle = Math.PI * 2.0 * i / 128;
            GL11.glVertex2f((center.x + (float) Math.cos(angle) * radius) * factor,
                    (center.y + (float) Math.sin(angle) * radius) * factor);
        }
        GL11.glEnd();
    }

    private static void color(Color color, float alpha) {
        GL11.glColor4f(color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f, alpha);
    }
}
