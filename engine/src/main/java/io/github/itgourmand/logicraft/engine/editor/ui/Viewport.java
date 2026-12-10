package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.editor.Box;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

public final class Viewport {
    public static final int GRID = 10;
    public static final int LEVELS = 21;
    private static final float SMALLEST_ZOOM = 0.33f;
    private static final float LARGEST_ZOOM = 3.0f;
    private static final int DEFAULT_LEVEL = 10;
    private static final float[] ZOOMS = new float[LEVELS];

    static {
        for (int level = 0; level < LEVELS; level++) {
            ZOOMS[level] = (float) (SMALLEST_ZOOM * Math.pow(LARGEST_ZOOM / SMALLEST_ZOOM, level / (double) (LEVELS - 1)));
        }
    }

    private int level = DEFAULT_LEVEL;
    private float offsetX;
    private float offsetY;

    public float zoom() {
        return ZOOMS[level];
    }

    public int level() {
        return level;
    }

    public int zoomPercent() {
        return level * 10;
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
        int next = Math.max(0, Math.min(LEVELS - 1, requested));
        if (next == level) return;
        double gridX = toGridX(screenX, canvasLeft);
        double gridY = toGridY(screenY, canvasTop);
        level = next;
        offsetX = (float) (screenX - canvasLeft - gridX * zoom());
        offsetY = (float) (screenY - canvasTop - gridY * zoom());
    }

    public void fit(Box content, int canvasWidth, int canvasHeight) {
        if (content == null || content.width() <= 0 && content.height() <= 0) {
            level = DEFAULT_LEVEL;
            offsetX = canvasWidth / 2f - 200 * zoom();
            offsetY = canvasHeight / 2f - 150 * zoom();
            return;
        }
        Box padded = content.expand(30);
        int chosen = 0;
        for (int candidate = 0; candidate <= DEFAULT_LEVEL; candidate++) {
            if (padded.width() * ZOOMS[candidate] <= canvasWidth && padded.height() * ZOOMS[candidate] <= canvasHeight) chosen = candidate;
        }
        level = chosen;
        offsetX = canvasWidth / 2f - padded.centerX() * zoom();
        offsetY = canvasHeight / 2f - padded.centerY() * zoom();
    }
}
