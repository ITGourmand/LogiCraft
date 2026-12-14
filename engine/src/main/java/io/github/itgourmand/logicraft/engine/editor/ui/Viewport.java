package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.editor.Box;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

import java.util.ArrayList;
import java.util.List;

public final class Viewport {
    public static final int GRID = 10;
    private static final float SMALLEST_ZOOM = 0.25f;
    private static final float LARGEST_ZOOM = 3.0f;
    private static final float SMALLEST_STEP = 1.12f;
    private static final float[] PIXELS_BELOW_ONE = {1 / 4f, 1 / 3f, 1 / 2f};

    private int pixelsPerScreenUnit;
    private float[] zooms;
    private int level;
    private float offsetX;
    private float offsetY;

    public Viewport() {
        usePixelsPerScreenUnit(1);
    }

    /**
     * The zoom levels make a grid unit a whole number of the screen's real pixels (or a simple fraction of one when far
     * out): every line of the same thickness then covers the same number of pixels wherever it lies. A ratio of the
     * real pixels that is not whole puts edges between pixels, and a line of 2 units turns out 1, 2 or 3 pixels thick.
     */
    public void usePixelsPerScreenUnit(int pixels) {
        int clamped = Math.max(1, pixels);
        if (clamped == pixelsPerScreenUnit) return;
        float previous = zooms == null ? 1f : zoom();
        pixelsPerScreenUnit = clamped;
        zooms = zoomLevels(clamped);
        level = nearestLevel(previous);
    }

    static float[] zoomLevels(int pixelsPerScreenUnit) {
        List<Float> candidates = new ArrayList<>();
        for (float fraction : PIXELS_BELOW_ONE) candidates.add(fraction / pixelsPerScreenUnit);
        for (int pixels = 1; pixels <= LARGEST_ZOOM * pixelsPerScreenUnit; pixels++) candidates.add(pixels / (float) pixelsPerScreenUnit);
        List<Float> kept = new ArrayList<>();
        kept.add(1f);
        float last = 1f;
        for (float zoom : candidates) {
            if (zoom > 1f && zoom >= last * SMALLEST_STEP && zoom <= LARGEST_ZOOM) {
                kept.add(zoom);
                last = zoom;
            }
        }
        last = 1f;
        for (int index = candidates.size() - 1; index >= 0; index--) {
            float zoom = candidates.get(index);
            if (zoom < 1f && zoom * SMALLEST_STEP <= last && zoom >= SMALLEST_ZOOM) {
                kept.add(zoom);
                last = zoom;
            }
        }
        kept.sort(Float::compare);
        float[] levels = new float[kept.size()];
        for (int index = 0; index < levels.length; index++) levels[index] = kept.get(index);
        return levels;
    }

    private int nearestLevel(float zoom) {
        int nearest = 0;
        for (int index = 1; index < zooms.length; index++) {
            if (Math.abs(Math.log(zooms[index] / zoom)) < Math.abs(Math.log(zooms[nearest] / zoom))) nearest = index;
        }
        return nearest;
    }

    private int defaultLevel() {
        return nearestLevel(1f);
    }

    public float zoom() {
        return zooms[level];
    }

    public int level() {
        return level;
    }

    public int zoomPercent() {
        return Math.round(zoom() * 100);
    }

    public float offsetX() {
        return Math.round(offsetX);
    }

    public float offsetY() {
        return Math.round(offsetY);
    }

    public void panBy(double deltaX, double deltaY) {
        offsetX += (float) deltaX;
        offsetY += (float) deltaY;
    }

    public double toGridX(double screenX, int canvasLeft) {
        return (screenX - canvasLeft - offsetX()) / zoom();
    }

    public double toGridY(double screenY, int canvasTop) {
        return (screenY - canvasTop - offsetY()) / zoom();
    }

    public float toScreenX(double gridX, int canvasLeft) {
        return (float) (canvasLeft + offsetX() + gridX * zoom());
    }

    public float toScreenY(double gridY, int canvasTop) {
        return (float) (canvasTop + offsetY() + gridY * zoom());
    }

    public static GridPoint snap(double gridX, double gridY) {
        return new GridPoint((int) Math.round(gridX / GRID) * GRID, (int) Math.round(gridY / GRID) * GRID);
    }

    public void zoomAround(int steps, double screenX, double screenY, int canvasLeft, int canvasTop) {
        setLevel(level + steps, screenX, screenY, canvasLeft, canvasTop);
    }

    public void setLevel(int requested, double screenX, double screenY, int canvasLeft, int canvasTop) {
        int next = Math.max(0, Math.min(zooms.length - 1, requested));
        if (next == level) return;
        double gridX = toGridX(screenX, canvasLeft);
        double gridY = toGridY(screenY, canvasTop);
        level = next;
        offsetX = (float) (screenX - canvasLeft - gridX * zoom());
        offsetY = (float) (screenY - canvasTop - gridY * zoom());
    }

    public void fit(Box content, int canvasWidth, int canvasHeight) {
        if (content == null || content.width() <= 0 && content.height() <= 0) {
            level = defaultLevel();
            offsetX = canvasWidth / 2f - 200 * zoom();
            offsetY = canvasHeight / 2f - 150 * zoom();
            return;
        }
        Box padded = content.expand(30);
        int chosen = 0;
        for (int candidate = 0; candidate <= defaultLevel(); candidate++) {
            if (padded.width() * zooms[candidate] <= canvasWidth && padded.height() * zooms[candidate] <= canvasHeight) chosen = candidate;
        }
        level = chosen;
        offsetX = canvasWidth / 2f - padded.centerX() * zoom();
        offsetY = canvasHeight / 2f - padded.centerY() * zoom();
    }
}
