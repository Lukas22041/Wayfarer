package wayfarer.procgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CustomCampaignEntityAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.SectorGenProgress;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.characters.CharacterCreationData;
import com.fs.starfarer.api.impl.campaign.ids.Entities;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.procgen.Constellation;
import com.fs.starfarer.api.impl.campaign.procgen.NebulaEditor;
import com.fs.starfarer.api.impl.campaign.procgen.SectorProcGen;
import com.fs.starfarer.api.impl.campaign.procgen.StarAge;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator.CustomConstellationParams;
import com.fs.starfarer.api.impl.campaign.procgen.themes.DerelictThemeGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.MiscellaneousThemeGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RemnantThemeGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RuinsThemeGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.SectorThemeGenerator;
import com.fs.starfarer.api.impl.campaign.procgen.themes.ThemeGenContext;
import com.fs.starfarer.api.impl.campaign.procgen.themes.ThemeGenerator;
import com.fs.starfarer.api.impl.campaign.terrain.HyperspaceTerrainPlugin;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.Pair;
import com.fs.starfarer.api.util.WeightedRandomPicker;

import wayfarer.procgen.clusters.ClusterGenerator;
import wayfarer.procgen.themes.WayfarerDerelictThemeGenerator;
import wayfarer.procgen.themes.WayfarerMiscellaneousThemeGenerator;
import wayfarer.procgen.themes.WayfarerRemnantThemeGenerator;
import wayfarer.procgen.themes.WayfarerRuinsThemeGenerator;

/**
 * Replaces vanilla's SectorProcGen (registered through "plugins" -> "newGameSectorProcGen" in data/config/settings.json).
 *
 * Based on vanilla's generate(), using the sector size from settings.json ("sectorWidth"/"sectorHeight", which
 * Wayfarer increases) for both constellation placement and the hyperspace nebula carving. The nebula grid itself
 * comes from Wayfarer's enlarged data/campaign/terrain/hyperspace_map.png.
 */
public class WayfarerSectorProcgen extends SectorProcGen {

    /** Vanilla sector size, used to scale the "small" sector padding and to place the abyss label. */
    public static final float VANILLA_SECTOR_WIDTH = 164000f;
    public static final float VANILLA_SECTOR_HEIGHT = 104000f;

    /** The Orion-Perseus Abyss map label, and where vanilla's SectorGen puts it. */
    public static final String ABYSS_LABEL_ID = "opabyss_label_id";
    public static final float VANILLA_ABYSS_LABEL_X = -65000f;
    public static final float VANILLA_ABYSS_LABEL_Y = -47000f;

    /**
     * Upper limit on constellations. Vanilla uses 100, but placement is limited by free space long before that
     * (around 50 in vanilla). Raised so that a larger sector is filled at the same density instead of hitting the cap.
     */
    public static final int MAX_CONSTELLATIONS = 200;

    /**
     * Multiplier on vanilla's number of random nebula arcs. Each arc already grows with the sector width, so this
     * brings the share of hyperspace they clear back to vanilla's (measured by simulating the carving).
     */
    public static final float ARC_COUNT_MULT = 1.5f;

    @Override
    public void generate(CharacterCreationData data, SectorGenProgress progress) {
        float w = Global.getSettings().getFloat("sectorWidth");
        float h = Global.getSettings().getFloat("sectorHeight");

        boolean small = "small".equals(data.getSectorSize());
        StarAge sectorAge = data.getSectorAge();
        if (sectorAge == null) {
            sectorAge = StarAge.ANY;
        }

        int cellsWide = (int) (w / CELL_SIZE);
        int cellsHigh = (int) (h / CELL_SIZE);

        boolean[][] cells = new boolean[cellsWide][cellsHigh];

        int vPad = CONSTELLATION_CELLS / 2;
        int hPad = CONSTELLATION_CELLS / 2;
        if (small) {
            // Vanilla pads by a fixed 31000/19000 units; scale it with the sector so "small" grows by the same factor.
            hPad = (int) (31000f * (w / VANILLA_SECTOR_WIDTH) / CELL_SIZE);
            vPad = (int) (19000f * (h / VANILLA_SECTOR_HEIGHT) / CELL_SIZE);
        }

        for (int i = 0; i < cells.length; i++) {
            for (int j = 0; j < cells[0].length; j++) {
                if (i <= hPad || j <= vPad || i >= cellsWide - hPad || j >= cellsHigh - vPad) {
                    cells[i][j] = true;
                }
            }
        }

        // Before the blotOut below, so the space around the clusters is reserved like for the core worlds.
        ClusterGenerator clusters = new ClusterGenerator();
        clusters.generateSystems(w, h, sectorAge);

        // Keep space around the hand-made systems that already exist.
        for (StarSystemAPI system : Global.getSector().getStarSystems()) {
            int[] index = getIndex(system.getLocation());
            int x = Math.max(0, Math.min(cellsWide - 1, index[0]));
            int y = Math.max(0, Math.min(cellsHigh - 1, index[1]));
            blotOut(cells, x, y, 8);
        }

        // Orion-Perseus Abyss label and the Abyss itself. Both are anchored to the bottom left corner of the sector.
        blotOut(cells, 0, 0, 22);
        blotOut(cells, 16, 3, 16);
        blotOut(cells, 5, 11, 12);

        relocateAbyssLabel(w, h);

        progress.render("Generating sector...", 0.1f);

        List<CustomConstellationParams> custom = getCustomConstellations();

        List<Constellation> constellations = new ArrayList<Constellation>();
        for (int k = 0; k < MAX_CONSTELLATIONS; k++) {
            WeightedRandomPicker<Pair<Integer, Integer>> picker = new WeightedRandomPicker<Pair<Integer, Integer>>(StarSystemGenerator.random);
            for (int i = 0; i < cells.length; i++) {
                for (int j = 0; j < cells[0].length; j++) {
                    if (cells[i][j]) continue;
                    picker.add(new Pair<Integer, Integer>(i, j));
                }
            }

            Pair<Integer, Integer> pick = picker.pick();
            if (pick == null) break; // sector is full

            blotOut(cells, pick.one, pick.two, CONSTELLATION_CELLS);

            float x = pick.one * CELL_SIZE - w / 2f;
            float y = pick.two * CELL_SIZE - h / 2f;

            CustomConstellationParams params = new CustomConstellationParams(StarAge.ANY);
            if (!custom.isEmpty()) params = custom.remove(0);

            StarAge age = sectorAge;
            if (age == StarAge.ANY) {
                WeightedRandomPicker<StarAge> agePicker = new WeightedRandomPicker<StarAge>(StarSystemGenerator.random);
                agePicker.add(StarAge.YOUNG);
                agePicker.add(StarAge.AVERAGE);
                agePicker.add(StarAge.OLD);
                age = agePicker.pick();
            }

            params.age = age;
            params.location = new Vector2f(x, y);
            Constellation c = new StarSystemGenerator(params).generate();
            constellations.add(c);

            // Total isn't known up front, so progress approaches 0.9 as the sector fills up.
            progress.render("Generating constellations...", 0.1f + 0.8f * (float) k / (float) (k + 20));
        }

        carveHyperspace(w, clusters);

        clearAbyssalHyperspaceAndSetSystemTags();

        progress.render("Generating objects...", 0.9f);

        ThemeGenContext context = new ThemeGenContext();
        context.constellations = constellations;
        float themeScale = (w * h) / (VANILLA_SECTOR_WIDTH * VANILLA_SECTOR_HEIGHT);
        generateThemes(context, themeScale);

        // After the themes: vanilla core systems are still untagged while themes run, and themes treat untagged
        // systems as core, so the clusters are only tagged (and populated) now.
        clusters.populate();

        progress.render("Finishing generation...", 1f);

        logResults(context, w, h, themeScale);
    }

    /**
     * Runs vanilla's SectorThemeGenerator, with the four vanilla theme generators swapped for Wayfarer's scaled
     * versions. Only entries whose class is exactly the vanilla class are swapped, so themes added by other mods,
     * including mods that replace a vanilla generator with their own subclass, run unchanged. The list is restored
     * afterwards.
     */
    protected void generateThemes(ThemeGenContext context, float scale) {
        List<ThemeGenerator> generators = SectorThemeGenerator.generators;
        List<ThemeGenerator> original = new ArrayList<ThemeGenerator>(generators);
        try {
            for (int i = 0; i < generators.size(); i++) {
                generators.set(i, getScaledReplacement(generators.get(i), scale));
            }
            SectorThemeGenerator.generate(context);
        } finally {
            generators.clear();
            generators.addAll(original);
        }
    }

    protected ThemeGenerator getScaledReplacement(ThemeGenerator generator, float scale) {
        Class<?> type = generator.getClass();
        if (type == DerelictThemeGenerator.class) return new WayfarerDerelictThemeGenerator(scale);
        if (type == RemnantThemeGenerator.class) return new WayfarerRemnantThemeGenerator(scale);
        if (type == RuinsThemeGenerator.class) return new WayfarerRuinsThemeGenerator(scale);
        if (type == MiscellaneousThemeGenerator.class) return new WayfarerMiscellaneousThemeGenerator(scale);
        return generator;
    }

    protected void logResults(ThemeGenContext context, float w, float h, float themeScale) {
        int procgenSystems = 0;
        for (Constellation c : context.constellations) {
            procgenSystems += c.getSystems().size();
        }

        Map<String, Integer> themeCounts = new TreeMap<String, Integer>();
        for (String theme : context.majorThemes.values()) {
            Integer current = themeCounts.get(theme);
            themeCounts.put(theme, current == null ? 1 : current + 1);
        }
        int unthemed = context.constellations.size() - context.majorThemes.size();

        List<StarSystemAPI> systems = Global.getSector().getStarSystems();

        StringBuilder log = new StringBuilder();
        log.append("Wayfarer procgen finished. Sector ").append((int) w).append(" x ").append((int) h)
                .append(", theme scale ").append(String.format("%.2f", themeScale)).append("\n");
        log.append("  Constellations: ").append(context.constellations.size())
                .append(", procgen systems: ").append(procgenSystems)
                .append(", all systems in sector: ").append(systems.size()).append("\n");
        log.append("  Constellations per theme:\n");
        for (Map.Entry<String, Integer> entry : themeCounts.entrySet()) {
            log.append("    ").append(entry.getKey()).append(": ").append(entry.getValue()).append("\n");
        }
        log.append("    no theme: ").append(unthemed).append("\n");
        log.append("  Remnant systems: ").append(countTagged(systems, Tags.THEME_REMNANT_MAIN)).append(" main (")
                .append(countTagged(systems, Tags.THEME_REMNANT_MAIN, Tags.THEME_REMNANT_DESTROYED)).append(" destroyed, ")
                .append(countTagged(systems, Tags.THEME_REMNANT_MAIN, Tags.THEME_REMNANT_SUPPRESSED)).append(" suppressed, ")
                .append(countTagged(systems, Tags.THEME_REMNANT_MAIN, Tags.THEME_REMNANT_RESURGENT)).append(" resurgent), ")
                .append(countTagged(systems, Tags.THEME_REMNANT_SECONDARY)).append(" secondary\n");
        log.append("  Ruins systems: ").append(countTagged(systems, Tags.THEME_RUINS_MAIN)).append(" main, ")
                .append(countTagged(systems, Tags.THEME_RUINS_SECONDARY)).append(" secondary\n");
        log.append("  Derelict: ").append(countEntities(systems, Entities.DERELICT_MOTHERSHIP)).append(" motherships, ")
                .append(countEntities(systems, Entities.DERELICT_SURVEY_SHIP)).append(" survey ships, ")
                .append(countTagged(systems, Tags.THEME_DERELICT_PROBES)).append(" systems with probes, ")
                .append(countEntities(systems, Entities.DERELICT_CRYOSLEEPER)).append(" cryosleepers\n");
        log.append("  Misc systems: ").append(countTagged(systems, Tags.THEME_MISC)).append(" populated, ")
                .append(countTagged(systems, Tags.THEME_MISC_SKIP)).append(" left empty\n");
        log.append("  Coronal taps: ").append(countEntities(systems, Entities.CORONAL_TAP))
                .append(", gates (including the core worlds): ").append(countGates(systems));

        Global.getLogger(WayfarerSectorProcgen.class).info(log.toString());
    }

    /** Systems that have all the given tags. */
    protected static int countTagged(List<StarSystemAPI> systems, String... tags) {
        int count = 0;
        OUTER:
        for (StarSystemAPI system : systems) {
            for (String tag : tags) {
                if (!system.hasTag(tag)) continue OUTER;
            }
            count++;
        }
        return count;
    }

    protected static int countEntities(List<StarSystemAPI> systems, String customEntityType) {
        int count = 0;
        for (StarSystemAPI system : systems) {
            for (CustomCampaignEntityAPI entity : system.getCustomEntities()) {
                if (customEntityType.equals(entity.getCustomEntityType())) count++;
            }
        }
        return count;
    }

    protected static int countGates(List<StarSystemAPI> systems) {
        int count = 0;
        for (StarSystemAPI system : systems) {
            count += system.getEntitiesWithTag(Tags.GATE).size();
        }
        return count;
    }

    /**
     * The "Orion-Perseus Abyss" map label is placed by SectorGen (vanilla) or VanillaSystemsGenerator (Nexerelin)
     * before procgen runs, at a spot that only matches the abyss for the vanilla sector size. Move it so it keeps
     * its vanilla offset from the bottom left corner, where the abyss is anchored. RAT places the Abyssal Depths
     * entrance at this label (in onGameLoad, after procgen).
     */
    protected void relocateAbyssLabel(float w, float h) {
        SectorEntityToken label = Global.getSector().getHyperspace().getEntityById(ABYSS_LABEL_ID);
        if (label == null) return;

        float offsetX = VANILLA_ABYSS_LABEL_X + VANILLA_SECTOR_WIDTH / 2f;
        float offsetY = VANILLA_ABYSS_LABEL_Y + VANILLA_SECTOR_HEIGHT / 2f;
        label.setFixedLocation(-w / 2f + offsetX, -h / 2f + offsetY);
    }

    /**
     * Vanilla's hyperspace nebula carving: a spiral from the outside towards the center, plus random arcs (more of them
     * than vanilla, see ARC_COUNT_MULT). Then the lanes from the clusters to the core and between the closest two
     * clusters.
     */
    protected void carveHyperspace(float w, ClusterGenerator clusters) {
        HyperspaceTerrainPlugin hyper = (HyperspaceTerrainPlugin) Misc.getHyperspaceTerrain().getPlugin();
        NebulaEditor editor = new NebulaEditor(hyper);
        editor.regenNoise();
        editor.noisePrune(0.8f);
        editor.regenNoise();

        Random random = StarSystemGenerator.random;

        float angleOffset = random.nextFloat() * 360f;
        editor.clearArc(0f, 0f, w / 2f, w / 2f + 3000,
                angleOffset + 0f, angleOffset + 360f * (2f + random.nextFloat() * 2f), 0.01f, 0.33f);

        // Wayfarer: scaled by ARC_COUNT_MULT
        int numArcs = (int) ((20f + 8f * random.nextFloat()) * ARC_COUNT_MULT);
        for (int i = 0; i < numArcs; i++) {
            float dist = w / 2f + w / 2f * random.nextFloat();
            float angle = random.nextFloat() * 360f;

            Vector2f dir = Misc.getUnitVectorAtDegreeAngle(angle);
            dir.scale(dist - (w / 12f + w / 3f * random.nextFloat()));

            float width = 800f * (1f + 2f * random.nextFloat());
            float clearThreshold = 0.5f * random.nextFloat();

            editor.clearArc(dir.x, dir.y, dist - width / 2f, dist + width / 2f, 0, 360f, clearThreshold);
        }

        clusters.carveLanes(editor);
    }
}
