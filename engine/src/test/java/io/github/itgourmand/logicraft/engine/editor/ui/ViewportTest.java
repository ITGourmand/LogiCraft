package io.github.itgourmand.logicraft.engine.editor.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ViewportTest {
    @Test
    void everyZoomFromOneUpMakesAGridUnitAWholeNumberOfRealPixels() {
        for (int guiScale = 1; guiScale <= 9; guiScale++) {
            float[] levels = Viewport.zoomLevels(guiScale);
            boolean hasOne = false;
            for (int index = 0; index < levels.length; index++) {
                float realPixels = levels[index] * guiScale;
                if (levels[index] == 1f) hasOne = true;
                if (realPixels >= 1f) assertTrue(Math.abs(realPixels - Math.round(realPixels)) < 1e-4f, "scale " + guiScale + ": " + levels[index]);
                assertTrue(levels[index] >= 0.25f - 1e-6f && levels[index] <= 3f + 1e-6f, "scale " + guiScale + ": " + levels[index]);
                if (index > 0) assertTrue(levels[index] / levels[index - 1] >= 1.12f - 1e-4f || levels[index] == 1f || levels[index - 1] == 1f,
                        "scale " + guiScale + ": steps far enough apart");
            }
            assertTrue(hasOne, "scale " + guiScale + " keeps 100%");
            assertTrue(levels.length >= 5, "scale " + guiScale + " has room to zoom: " + levels.length);
        }
    }

    @Test
    void theViewKeepsItsZoomWhenTheGameChangesItsScale() {
        Viewport viewport = new Viewport();
        assertEquals(100, viewport.zoomPercent());
        viewport.usePixelsPerScreenUnit(3);
        assertEquals(100, viewport.zoomPercent());
        viewport.zoomAround(1, 0, 0, 0, 0);
        assertEquals(133, viewport.zoomPercent());
        viewport.usePixelsPerScreenUnit(4);
        assertEquals(125, viewport.zoomPercent(), "the nearest level at the new scale");
    }
}
