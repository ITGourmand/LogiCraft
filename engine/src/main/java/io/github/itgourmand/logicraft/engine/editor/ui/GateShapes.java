package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

/**
 * Curved shapes for a painter that only fills rectangles: a shape is cut into rows, and each row of an outlined shape
 * is its ink border on both sides of its paper inside. Coordinates face east with the component's location at 0,0,
 * and are turned to the component's facing when filled.
 */
final class GateShapes {
    interface Profile {
        float left(float y);

        float right(float y);
    }

    interface Curve {
        float x(float y);
    }

    private final Painter painter;
    private final GridPoint origin;
    private final Facing facing;
    private final float row;
    private final float halfStroke;

    GateShapes(Painter painter, GridPoint origin, Facing facing, float row, float stroke) {
        this.painter = painter;
        this.origin = origin;
        this.facing = facing;
        this.row = row;
        this.halfStroke = stroke / 2f;
    }

    static Profile disk(float centerX, float centerY, float radius) {
        return new Profile() {
            public float left(float y) {
                return centerX - halfChord(y);
            }

            public float right(float y) {
                return centerX + halfChord(y);
            }

            private float halfChord(float y) {
                float dy = y - centerY;
                return (float) Math.sqrt(Math.max(0f, radius * radius - dy * dy));
            }
        };
    }

    static Profile triangle(float back, float tip, float halfHeight) {
        return new Profile() {
            public float left(float y) {
                return back;
            }

            public float right(float y) {
                return tip - (tip - back) * Math.min(1f, Math.abs(y) / halfHeight);
            }
        };
    }

    void ring(float centerX, float centerY, float radius, int ink, int paper) {
        outlined(disk(centerX, centerY, radius), centerY - radius, centerY + radius, Float.POSITIVE_INFINITY, ink, paper);
    }

    void outlined(Profile profile, float top, float bottom, float clipRight, int ink, int paper) {
        float first = (float) Math.floor((top - halfStroke) / row) * row;
        float last = bottom + halfStroke;
        int samples = samplesPerRow();
        float sampleStep = (row + 2 * halfStroke) / (samples - 1);
        for (int index = 0; ; index++) {
            float rowTop = first + index * row;
            if (rowTop >= last) break;
            float rowBottom = rowTop + row;
            float outerLeft = Float.POSITIVE_INFINITY;
            float outerRight = Float.NEGATIVE_INFINITY;
            float innerLeft = Float.NEGATIVE_INFINITY;
            float innerRight = Float.POSITIVE_INFINITY;
            for (int sample = 0; sample < samples; sample++) {
                float y = rowTop - halfStroke + sample * sampleStep;
                if (y < top || y > bottom) continue;
                float reach = reach(y, rowTop, rowBottom);
                if (reach < 0) continue;
                float left = profile.left(y);
                float right = profile.right(y);
                outerLeft = Math.min(outerLeft, left - reach);
                outerRight = Math.max(outerRight, right + reach);
                innerLeft = Math.max(innerLeft, left + reach);
                innerRight = Math.min(innerRight, right - reach);
            }
            if (outerLeft >= outerRight) continue;
            outerRight = Math.min(outerRight, clipRight);
            boolean hollow = rowTop >= top + halfStroke && rowBottom <= bottom - halfStroke && innerLeft < innerRight;
            float fillTop = Math.max(rowTop, top - halfStroke);
            float fillBottom = Math.min(rowBottom, last);
            if (!hollow) {
                fill(outerLeft, fillTop, outerRight, fillBottom, ink);
                continue;
            }
            innerRight = Math.min(innerRight, outerRight);
            if (paper != 0 && opaque(ink) && opaque(paper)) {
                fill(outerLeft, fillTop, outerRight, fillBottom, ink);
                fill(innerLeft, fillTop, innerRight, fillBottom, paper);
                continue;
            }
            fill(outerLeft, fillTop, innerLeft, fillBottom, ink);
            if (paper != 0) fill(innerLeft, fillTop, innerRight, fillBottom, paper);
            fill(innerRight, fillTop, outerRight, fillBottom, ink);
        }
    }

    void stroke(Curve curve, float top, float bottom, int color) {
        float first = (float) Math.floor((top - halfStroke) / row) * row;
        float last = bottom + halfStroke;
        int samples = samplesPerRow();
        float sampleStep = (row + 2 * halfStroke) / (samples - 1);
        for (int index = 0; ; index++) {
            float rowTop = first + index * row;
            if (rowTop >= last) break;
            float rowBottom = rowTop + row;
            float left = Float.POSITIVE_INFINITY;
            float right = Float.NEGATIVE_INFINITY;
            for (int sample = 0; sample < samples; sample++) {
                float y = Math.max(top, Math.min(bottom, rowTop - halfStroke + sample * sampleStep));
                float reach = reach(y, rowTop, rowBottom);
                if (reach < 0) continue;
                float x = curve.x(y);
                left = Math.min(left, x - reach);
                right = Math.max(right, x + reach);
            }
            if (left < right) fill(left, Math.max(rowTop, top - halfStroke), right, Math.min(rowBottom, last), color);
        }
    }

    void line(float x0, float y0, float x1, float y1, float thickness, int color) {
        float half = thickness / 2f;
        if (y0 == y1) fill(Math.min(x0, x1), y0 - half, Math.max(x0, x1), y0 + half, color);
        else fill(x0 - half, Math.min(y0, y1), x0 + half, Math.max(y0, y1), color);
    }

    GridPoint toLocal(GridPoint world) {
        return new GridPoint(world.x() - origin.x(), world.y() - origin.y()).rotate(facing, Facing.EAST);
    }

    private int samplesPerRow() {
        return (int) Math.ceil((row + 2 * halfStroke) / (halfStroke / 2f)) + 1;
    }

    /** How far the stroke reaches sideways into the row from a point of the outline at height y, or -1 when it does not. */
    private float reach(float y, float rowTop, float rowBottom) {
        float distance = y < rowTop ? rowTop - y : y > rowBottom ? y - rowBottom : 0f;
        if (distance > halfStroke) return -1f;
        return (float) Math.sqrt(halfStroke * halfStroke - distance * distance);
    }

    private static boolean opaque(int argb) {
        return (argb >>> 24) == 0xFF;
    }

    private void fill(float x0, float y0, float x1, float y1, int color) {
        if (x1 <= x0 || y1 <= y0) return;
        float ox = origin.x();
        float oy = origin.y();
        switch (facing) {
            case EAST -> painter.fill(ox + x0, oy + y0, ox + x1, oy + y1, color);
            case WEST -> painter.fill(ox - x1, oy - y1, ox - x0, oy - y0, color);
            case NORTH -> painter.fill(ox + y0, oy - x1, ox + y1, oy - x0, color);
            case SOUTH -> painter.fill(ox - y1, oy + x0, ox - y0, oy + x1, color);
        }
    }
}
