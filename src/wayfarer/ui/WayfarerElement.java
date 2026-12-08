package wayfarer.ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CustomUIPanelPlugin;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation;
import com.fs.starfarer.api.ui.UIPanelAPI;

/**
 * Base for Wayfarer's UI elements: a {@link CustomPanelAPI} driven by this plugin. Draws nothing itself.
 * <p>
 * Subclasses render, advance and parse input by overriding {@link #renderImpl}, {@link #renderBelowImpl},
 * {@link #advanceImpl} and {@link #processInputImpl}. Clicks and hover are tracked here and reported through
 * lambdas; the {@code onRender}/{@code onAdvance}/... lambdas are for adding extra logic to an element.
 * <p>
 * Consumed events are ignored. {@link #onPress} fires on mouse down over the element, {@link #onClick} only when
 * the same button is released over it.
 */
public class WayfarerElement implements CustomUIPanelPlugin {

    protected final CustomPanelAPI panel;
    private TooltipMakerAPI innerElement;

    private boolean enabled = true;
    private boolean hovering = false;
    /** Mouse button (0 = left, 1 = right) held since a press on this element, or -1. */
    private int heldButton = -1;

    private Map<String, Object> customData;

    private final List<Consumer<PositionAPI>> positionHooks = new ArrayList<>();
    private final List<Consumer<Float>> advanceHooks = new ArrayList<>();
    private final List<Consumer<Float>> renderBelowHooks = new ArrayList<>();
    private final List<Consumer<Float>> renderHooks = new ArrayList<>();
    private final List<Consumer<List<InputEventAPI>>> inputHooks = new ArrayList<>();

    private final List<Consumer<InputEventAPI>> pressHooks = new ArrayList<>();
    private final List<Consumer<InputEventAPI>> clickHooks = new ArrayList<>();
    private final List<Consumer<InputEventAPI>> clickOutsideHooks = new ArrayList<>();
    private final List<Consumer<InputEventAPI>> releaseHooks = new ArrayList<>();
    private final List<Consumer<InputEventAPI>> dragHooks = new ArrayList<>();
    private final List<Consumer<InputEventAPI>> hoverHooks = new ArrayList<>();
    private final List<Consumer<InputEventAPI>> hoverEnterHooks = new ArrayList<>();
    private final List<Consumer<InputEventAPI>> hoverExitHooks = new ArrayList<>();

    /** Creates the element without adding it anywhere; add {@link #getPanel()} to a parent yourself. */
    public WayfarerElement(float width, float height) {
        panel = Global.getSettings().createCustom(width, height, this);
    }

    /** Creates the element and appends it to a tooltip (flows like any other tooltip entry). */
    public WayfarerElement(TooltipMakerAPI parent, float width, float height) {
        this(width, height);
        parent.addCustom(panel, 0f);
    }

    /** Creates the element and adds it to a panel; position it through {@link #getPosition()}. */
    public WayfarerElement(UIPanelAPI parent, float width, float height) {
        this(width, height);
        parent.addComponent(panel);
    }


    public CustomPanelAPI getPanel() {
        return panel;
    }

    public PositionAPI getPosition() {
        return panel.getPosition();
    }

    public float getX() {
        return panel.getPosition().getX();
    }

    public float getY() {
        return panel.getPosition().getY();
    }

    public float getWidth() {
        return panel.getPosition().getWidth();
    }

    public float getHeight() {
        return panel.getPosition().getHeight();
    }

    /** A tooltip element filling this panel for stock content, created on first use. */
    public TooltipMakerAPI getInnerElement() {
        if (innerElement == null) {
            innerElement = panel.createUIElement(getWidth(), getHeight(), false);
            panel.addUIElement(innerElement).inTL(0f, 0f);
        }
        return innerElement;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** A disabled element ignores mouse input. */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isHovering() {
        return hovering;
    }

    /** True while a mouse button pressed on this element is still down. */
    public boolean isHeld() {
        return heldButton != -1;
    }

    public Object getCustomData(String key) {
        return customData == null ? null : customData.get(key);
    }

    public void setCustomData(String key, Object value) {
        if (customData == null) customData = new HashMap<>();
        customData.put(key, value);
    }

    public boolean contains(float x, float y) {
        PositionAPI p = panel.getPosition();
        return x >= p.getX() && x <= p.getX() + p.getWidth() && y >= p.getY() && y <= p.getY() + p.getHeight();
    }


    public void addTooltip(TooltipLocation location, float width, Consumer<TooltipMakerAPI> content) {
        UIUtils.addTooltip(getInnerElement(), panel, location, width, content);
    }

    public void playSound(String id) {
        Global.getSoundPlayer().playUISound(id, 1f, 1f);
    }

    public void playClickSound() {
        playSound("ui_button_pressed");
    }


    public void onPositionChanged(Consumer<PositionAPI> hook) {
        positionHooks.add(hook);
    }

    public void onAdvance(Consumer<Float> hook) {
        advanceHooks.add(hook);
    }

    public void onRenderBelow(Consumer<Float> hook) {
        renderBelowHooks.add(hook);
    }

    public void onRender(Consumer<Float> hook) {
        renderHooks.add(hook);
    }

    public void onInput(Consumer<List<InputEventAPI>> hook) {
        inputHooks.add(hook);
    }

    /** A mouse button went down over the element. */
    public void onPress(Consumer<InputEventAPI> hook) {
        pressHooks.add(hook);
    }

    /** A mouse button that was pressed on the element was released over it. */
    public void onClick(Consumer<InputEventAPI> hook) {
        clickHooks.add(hook);
    }

    /** A mouse button went down somewhere else. */
    public void onClickOutside(Consumer<InputEventAPI> hook) {
        clickOutsideHooks.add(hook);
    }

    /** A mouse button that was pressed on the element was released, wherever the mouse is. */
    public void onRelease(Consumer<InputEventAPI> hook) {
        releaseHooks.add(hook);
    }

    /** The mouse moved while a button pressed on the element is held. */
    public void onDrag(Consumer<InputEventAPI> hook) {
        dragHooks.add(hook);
    }

    public void onHover(Consumer<InputEventAPI> hook) {
        hoverHooks.add(hook);
    }

    public void onHoverEnter(Consumer<InputEventAPI> hook) {
        hoverEnterHooks.add(hook);
    }

    /** Fires with null as the event when hover ends because the element stopped receiving input. */
    public void onHoverExit(Consumer<InputEventAPI> hook) {
        hoverExitHooks.add(hook);
    }


    /** Draws under the panel's child elements. */
    protected void renderBelowImpl(float alphaMult) {
    }

    /** Draws over the panel's child elements. */
    protected void renderImpl(float alphaMult) {
    }

    protected void advanceImpl(float amount) {
    }

    /** Input parsing beyond click and hover. Runs after the element's own mouse tracking. */
    protected void processInputImpl(List<InputEventAPI> events) {
    }

    protected void positionChangedImpl(PositionAPI position) {
    }


    @Override
    public final void positionChanged(PositionAPI position) {
        if (position == null) return;
        positionChangedImpl(position);
        for (Consumer<PositionAPI> hook : positionHooks) hook.accept(position);
    }

    @Override
    public final void renderBelow(float alphaMult) {
        renderBelowImpl(alphaMult);
        for (Consumer<Float> hook : renderBelowHooks) hook.accept(alphaMult);
    }

    @Override
    public final void render(float alphaMult) {
        renderImpl(alphaMult);
        for (Consumer<Float> hook : renderHooks) hook.accept(alphaMult);
    }

    @Override
    public final void advance(float amount) {
        // processInput is not called for a hidden panel, so a hover that was active when it got hidden would
        // otherwise stick until the mouse moves over it again.
        if ((hovering || isHeld()) && (!enabled || panel.getOpacity() <= 0f)) {
            heldButton = -1;
            setHovering(false, null);
        }
        advanceImpl(amount);
        for (Consumer<Float> hook : advanceHooks) hook.accept(amount);
    }

    @Override
    public final void processInput(List<InputEventAPI> events) {
        if (events == null) return;

        if (enabled && panel.getOpacity() > 0f) {
            for (InputEventAPI event : events) {
                if (event.isConsumed() || !event.isMouseEvent()) continue;
                handleMouseEvent(event);
            }
        } else if (hovering) {
            setHovering(false, null);
        }

        processInputImpl(events);
        for (Consumer<List<InputEventAPI>> hook : inputHooks) hook.accept(events);
    }

    private void handleMouseEvent(InputEventAPI event) {
        boolean inside = contains(event.getX(), event.getY());

        if (inside != hovering) setHovering(inside, event);
        if (inside) {
            for (Consumer<InputEventAPI> hook : hoverHooks) hook.accept(event);
        }

        if (event.isMouseDownEvent()) {
            if (inside) {
                heldButton = event.getEventValue();
                for (Consumer<InputEventAPI> hook : pressHooks) hook.accept(event);
                event.consume();
            } else {
                for (Consumer<InputEventAPI> hook : clickOutsideHooks) hook.accept(event);
            }
        } else if (event.isMouseUpEvent()) {
            if (heldButton != -1 && event.getEventValue() == heldButton) {
                heldButton = -1;
                for (Consumer<InputEventAPI> hook : releaseHooks) hook.accept(event);
                if (inside) {
                    for (Consumer<InputEventAPI> hook : clickHooks) hook.accept(event);
                    event.consume();
                }
            }
        } else if (event.isMouseMoveEvent() && isHeld()) {
            for (Consumer<InputEventAPI> hook : dragHooks) hook.accept(event);
        }
    }

    private void setHovering(boolean hovering, InputEventAPI event) {
        this.hovering = hovering;
        List<Consumer<InputEventAPI>> hooks = hovering ? hoverEnterHooks : hoverExitHooks;
        for (Consumer<InputEventAPI> hook : hooks) hook.accept(event);
    }

    @Override
    public void buttonPressed(Object buttonId) {
    }
}
