package wayfarer.patches;

import java.awt.Color;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.campaign.CustomCampaignEntity;

import patchlib.api.context.AfterContext;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.FieldMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import patchlib.api.query.FieldQuery;
import patchlib.api.query.MethodQuery;
import patchlib.api.spec.FieldQuerySpec;
import patchlib.api.spec.MethodQuerySpec;
import wayfarer.entities.waystar.WaystarTerrainPlugin;

/**
 * Waystars on the sector map, through the map's own custom entity icon (0.98.5a-RC9:
 * {@code com.fs.starfarer.coreui.oOOO.J}, the only map class with a {@code CustomCampaignEntity} field), so hover,
 * tooltip and course plotting stay vanilla.
 *
 * Vanilla hides custom entity icons in starscape mode; for waystars the icon acts as if it was off. On top of the
 * icon, on the map and the radar, a faint halo and a slowly pulsing version of the glow a star gets on hover in
 * starscape mode.
 */
@Patch(target = @ClassMatch(packageName = "com.fs.starfarer.coreui", packageRecursive = true,
        fieldMatches = @FieldMatch(type = CustomCampaignEntity.class)))
public class WaystarMapIconPatch {

    private static final FieldQuerySpec ICON_ENTITY = FieldQuery.create().type(SectorEntityToken.class).build();
    private static final FieldQuerySpec MAP = FieldQuery.create().subtype(UIPanelAPI.class).build();
    private static final MethodQuerySpec IS_RADAR_MODE = MethodQuery.create().methodName("isRadarMode").parameterCount(0).build();

    private static final float PULSE_SECONDS = 2.5f;
    /** Alpha of the halo and glows. The icon itself is dimmed the same way through iconColor in custom_entities.json. */
    private static final float BRIGHTNESS = 0.85f;
    private static final Color GLOW_COLOR = new Color(175, 160, 255);

    private static final Color HALO_COLOR = new Color(150, 130, 255);
    private static final float HALO_SIZE_MULT = 4f;
    /**
     * Zoomed far out, the icon's thin bright core fades below a pixel while the halo stays visible, opening a gap.
     * The glow is drawn at least this large to cover it, which also keeps waystars findable.
     */
    private static final float MIN_ICON_SIZE = 28f;

    private static SpriteAPI glow;
    private static SpriteAPI halo;

    /** 0.98.5a-RC9: the starscape check in the icon's visibility method {@code Ø00000()}, used for rendering and input. */
    @RedirectMethodCall(target = @MethodMatch(parameterCount = 0, returnType = boolean.class),
            call = @MethodMatch(methodName = "isStarscapeMode", parameterCount = 0))
    public static void redirectIsStarscapeMode(MethodCallContext context) {
        if (WaystarTerrainPlugin.isWaystar(context.<SectorEntityToken>getField(ICON_ENTITY).get())) {
            context.setResult(false);
            return;
        }
        context.setResult(context.call());
    }

    /** 0.98.5a-RC9: the icon render method {@code o00000(float, float)}, the class's only void (float, float). */
    @After(target = @MethodMatch(parameterTypes = {float.class, float.class}, returnType = void.class))
    public static void afterRenderIcon(AfterContext context) {
        SectorEntityToken entity = context.<SectorEntityToken>getField(ICON_ENTITY).get();
        if (!WaystarTerrainPlugin.isWaystar(entity)) return;
        Object map = context.getField(MAP).get();
        if (map == null) return;
        boolean radar = Boolean.TRUE.equals(context.getMethod(IS_RADAR_MODE, map).call());

        float factor = (Float) context.getArg(0);
        float alphaMult = (Float) context.getArg(1);
        // As the map sizes icons that scale with zoom. The radar draws them 1.5 times as large (0.75 x 2), relative to
        // the player fleet.
        float size = entity.getCustomEntitySpec().getIconWidth() * factor / 0.0375f;
        float x = entity.getLocation().x * factor;
        float y = entity.getLocation().y * factor;
        if (radar) {
            size *= 1.5f;
            Vector2f fleet = Global.getSector().getPlayerFleet().getLocation();
            x -= fleet.x * factor;
            y -= fleet.y * factor;
        } else {
            size = Math.max(MIN_ICON_SIZE, size);
            x = (int) x;
            y = (int) y;
        }

        double phase = (System.currentTimeMillis() % (long) (PULSE_SECONDS * 1000f)) / (PULSE_SECONDS * 1000.0);
        float pulse = 0.5f + 0.5f * (float) Math.sin(phase * Math.PI * 2.0);

        if (halo == null) halo = Global.getSettings().getSprite("wayfarer_waystar", "map_halo");
        float haloSize = size * HALO_SIZE_MULT;
        halo.setAdditiveBlend();
        halo.setColor(HALO_COLOR);
        halo.setSize(haloSize, haloSize);
        halo.setAlphaMult(alphaMult * 0.45f * BRIGHTNESS);
        halo.renderAtCenter(x, y);

        if (glow == null) glow = Global.getSettings().getSprite("wayfarer_waystar", "map_icon");
        glow.setAdditiveBlend();
        glow.setColor(GLOW_COLOR);

        glow.setAngle(0f);
        glow.setSize(size, size);
        glow.setAlphaMult(alphaMult * 0.6f * BRIGHTNESS);
        glow.renderAtCenter(x, y);

        // The hover glow of starscape stars: the icon stretched 3 x 1.5 and drawn crossed at 45 degrees.
        glow.setSize(size * 3f, size * 1.5f);
        glow.setAlphaMult(alphaMult * (0.3f + 0.25f * pulse) * BRIGHTNESS);
        glow.setAngle(45f);
        glow.renderAtCenter(x, y);
        glow.setAngle(-45f);
        glow.renderAtCenter(x, y);
        glow.setAngle(0f);
    }
}
