package wayfarer.ui;

import java.util.function.Consumer;

import com.fs.starfarer.api.ui.BaseTooltipCreator;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation;
import com.fs.starfarer.api.ui.UIComponentAPI;

public final class UIUtils {

    private UIUtils() {
    }

    /** Adds a hover tooltip to a component, built by the lambda when it opens. */
    public static void addTooltip(TooltipMakerAPI tooltip, UIComponentAPI to, TooltipLocation location, float width,
                                  Consumer<TooltipMakerAPI> content) {
        addTooltip(tooltip, to, location, width, false, content);
    }

    public static void addTooltip(TooltipMakerAPI tooltip, UIComponentAPI to, TooltipLocation location, float width,
                                  boolean recreateEveryFrame, Consumer<TooltipMakerAPI> content) {
        tooltip.addTooltipTo(new BaseTooltipCreator() {
            @Override
            public float getTooltipWidth(Object tooltipParam) {
                return width;
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object tooltipParam) {
                content.accept(tooltip);
            }
        }, to, location, recreateEveryFrame);
    }
}
