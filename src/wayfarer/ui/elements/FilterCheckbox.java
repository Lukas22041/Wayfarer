package wayfarer.ui.elements;

import java.awt.Color;
import java.util.function.Consumer;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.FaderUtil;

import wayfarer.ui.RenderUtils;
import wayfarer.ui.WayfarerElement;

/**
 * A replica of the sector map's filter checkboxes, with an optional icon in front of the label.
 * The icon is a white sprite, tinted like the label.
 */
public class FilterCheckbox extends WayfarerElement {

    public static final float ICON_SIZE = 16f;
    public static final float ICON_GAP = 5f;
    // Vanilla's checkbox caps its hover glow at 0.33.
    private static final float GLOW_MAX = 0.33f;

    private final LabelAPI label;
    private final float textWidth;
    private final SpriteAPI icon;
    // Vanilla's button glow timings.
    private final FaderUtil glow = new FaderUtil(0f, 0.05f, 0.25f);
    private boolean checked;
    private Consumer<Boolean> onToggle;

    public FilterCheckbox(UIPanelAPI parent, float width, float height, String text, SpriteAPI icon, boolean checked) {
        super(parent, width, height);
        this.icon = icon;
        this.checked = checked;

        FactionAPI faction = Global.getSector().getPlayerFaction();
        label = Global.getSettings().createLabel(text, Global.getSettings().getString("defaultFont"));
        label.setColor(faction.getBrightUIColor());
        textWidth = label.computeTextWidth(text);
        panel.addComponent(label).inMid()
                // Vanilla offsets this font by 1px; with an icon the label moves right so both are centred together.
                .setYAlignOffset(1f)
                .setXAlignOffset(icon == null ? 0f : (float) Math.floor((ICON_SIZE + ICON_GAP) / 2f));

        onHoverEnter(event -> {
            glow.fadeIn();
            playSound("ui_button_mouseover");
        });
        onHoverExit(event -> glow.fadeOut());
        // Toggles on press, like vanilla's checkboxes (quick mode buttons).
        onPress(event -> {
            if (!event.isLMBDownEvent()) return;
            this.checked = !this.checked;
            playClickSound();
            if (onToggle != null) onToggle.accept(this.checked);
        });
    }

    /** Width of the icon and label together. */
    public float getContentWidth() {
        return textWidth + (icon == null ? 0f : ICON_SIZE + ICON_GAP);
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean checked) {
        this.checked = checked;
    }

    /** Called with the new state when the player toggles the checkbox. */
    public void setOnToggle(Consumer<Boolean> onToggle) {
        this.onToggle = onToggle;
    }

    @Override
    protected void advanceImpl(float amount) {
        glow.advance(amount);
    }

    @Override
    protected void renderBelowImpl(float alphaMult) {
        Color dark = Global.getSector().getPlayerFaction().getDarkUIColor();
        float x = getX(), y = getY(), w = getWidth(), h = getHeight();

        // Same layers as vanilla's checkbox: dimmed background, fill when checked, border plus black inner ring.
        RenderUtils.fillRect(x, y, w, h, Color.black, alphaMult * 0.67f);
        if (checked) RenderUtils.fillRect(x + 1f, y + 1f, w - 2f, h - 2f, dark, alphaMult);
        RenderUtils.drawRectOutline(x, y, w, h, 1f, dark, alphaMult);
        RenderUtils.drawRectOutline(x + 1f, y + 1f, w - 2f, h - 2f, 1f, Color.black, alphaMult);
    }

    @Override
    protected void renderImpl(float alphaMult) {
        FactionAPI faction = Global.getSector().getPlayerFaction();
        float x = getX(), y = getY(), w = getWidth(), h = getHeight();

        if (icon != null) {
            float textLeft = label.getPosition().getCenterX() - textWidth / 2f;
            icon.setSize(ICON_SIZE, ICON_SIZE);
            icon.setColor(faction.getBrightUIColor());
            icon.setAlphaMult(alphaMult);
            icon.setNormalBlend();
            // Whole pixels keep the 16px sprite crisp.
            icon.render(Math.round(textLeft - ICON_GAP - ICON_SIZE), (float) Math.floor(y + (h - ICON_SIZE) / 2f));
        }

        float glowLevel = glow.getBrightness();
        if (glowLevel > 0f) {
            RenderUtils.fillRect(x + 2f, y + 2f, w - 4f, h - 4f, faction.getColor(),
                    alphaMult * glowLevel * GLOW_MAX, true);
        }
    }
}
