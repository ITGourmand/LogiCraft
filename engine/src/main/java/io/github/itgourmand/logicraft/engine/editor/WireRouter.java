package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

// Never runs along, ends on or bends on a foreign wire, and crosses wires only at right angles (crossings do not connect in Logisim).
final class WireRouter {
    static final int EAST = 0;
    static final int SOUTH = 1;
    static final int WEST = 2;
    static final int NORTH = 3;
    static final int ANY = -1;

    private static final int GRID = 10;
    private static final int MARGIN = 80;
    private static final int MAXIMUM_CELLS = 40_000;
    private static final int STEP_COST = 1;
    private static final int BEND_COST = 4;
    private static final int BODY_COST = 6;
    private static final int SIDEWAYS_COST = 8;
    private static final int[] DIRECTION_X = {1, 0, -1, 0};
    private static final int[] DIRECTION_Y = {0, 1, 0, -1};

    record Request(GridPoint start, GridPoint goal, int leaveStart, int enterGoal,
                   Collection<CircWire> obstacles, Set<GridPoint> blocked, Collection<Box> bodies) {
    }

    private WireRouter() {
    }

    static List<CircWire> route(Request request) {
        if (request.start().equals(request.goal())) return List.of();
        List<GridPoint> searched = search(request);
        int searchedCost = searched == null ? Integer.MAX_VALUE : cost(searched, request);
        List<GridPoint> best = null;
        int bestCost = searchedCost;
        for (List<GridPoint> candidate : simpleShapes(request.start(), request.goal())) {
            if (!isClean(candidate, request)) continue;
            int candidateCost = cost(candidate, request);
            if (candidateCost <= bestCost && (best == null || candidateCost < cost(best, request))) {
                best = candidate;
                bestCost = candidateCost;
            }
        }
        List<GridPoint> chosen = best != null ? best : searched;
        return chosen == null ? null : toWires(chosen);
    }

    static int opposite(int direction) {
        return direction == ANY ? ANY : (direction + 2) % 4;
    }

    static int directionOf(GridPoint from, GridPoint to) {
        if (to.x() > from.x()) return EAST;
        if (to.x() < from.x()) return WEST;
        if (to.y() > from.y()) return SOUTH;
        return NORTH;
    }

    private static List<List<GridPoint>> simpleShapes(GridPoint start, GridPoint goal) {
        List<List<GridPoint>> shapes = new ArrayList<>();
        if (start.x() == goal.x() || start.y() == goal.y()) shapes.add(List.of(start, goal));
        shapes.add(compact(List.of(start, new GridPoint(goal.x(), start.y()), goal)));
        shapes.add(compact(List.of(start, new GridPoint(start.x(), goal.y()), goal)));
        int middleX = snap((start.x() + goal.x()) / 2.0, start.x());
        int middleY = snap((start.y() + goal.y()) / 2.0, start.y());
        int reach = Math.max(Math.abs(goal.x() - start.x()), Math.abs(goal.y() - start.y())) + 4 * GRID;
        for (int offset = 0; offset <= reach; offset += GRID) {
            for (int sign : offset == 0 ? new int[]{1} : new int[]{-1, 1}) {
                int bendX = middleX + sign * offset;
                int bendY = middleY + sign * offset;
                shapes.add(compact(List.of(start, new GridPoint(bendX, start.y()), new GridPoint(bendX, goal.y()), goal)));
                shapes.add(compact(List.of(start, new GridPoint(start.x(), bendY), new GridPoint(goal.x(), bendY), goal)));
            }
        }
        return shapes;
    }

    private static List<GridPoint> compact(List<GridPoint> points) {
        List<GridPoint> result = new ArrayList<>();
        for (GridPoint point : points) {
            if (!result.isEmpty() && result.get(result.size() - 1).equals(point)) continue;
            if (result.size() >= 2) {
                GridPoint before = result.get(result.size() - 2);
                GridPoint last = result.get(result.size() - 1);
                boolean straight = (before.x() == last.x() && last.x() == point.x()) || (before.y() == last.y() && last.y() == point.y());
                if (straight) {
                    boolean reverses = Integer.signum(last.x() - before.x()) != Integer.signum(point.x() - last.x())
                            || Integer.signum(last.y() - before.y()) != Integer.signum(point.y() - last.y());
                    if (reverses) return List.of();
                    result.set(result.size() - 1, point);
                    continue;
                }
            }
            result.add(point);
        }
        return result;
    }

    private static int snap(double value, int residueOf) {
        int residue = Math.floorMod(residueOf, GRID);
        return (int) Math.round((value - residue) / GRID) * GRID + residue;
    }

    private static boolean isClean(List<GridPoint> path, Request request) {
        if (path.size() < 2) return false;
        Set<GridPoint> foreignEnds = foreignEnds(request);
        for (int index = 0; index + 1 < path.size(); index++) {
            GridPoint from = path.get(index);
            GridPoint to = path.get(index + 1);
            CircWire segment = new CircWire(from, to);
            for (GridPoint point : foreignEnds) {
                if (point.equals(request.start()) || point.equals(request.goal())) continue;
                if (WireGeometry.contains(segment, point)) return false;
            }
            for (CircWire obstacle : request.obstacles()) {
                if (WireGeometry.isHorizontal(segment) == WireGeometry.isHorizontal(obstacle) && overlapsAlong(segment, obstacle)) return false;
                if (index > 0 && WireGeometry.contains(obstacle, from)) return false;
            }
        }
        return true;
    }

    private static Set<GridPoint> foreignEnds(Request request) {
        Set<GridPoint> ends = new HashSet<>(request.blocked());
        for (CircWire obstacle : request.obstacles()) {
            ends.add(obstacle.from());
            ends.add(obstacle.to());
        }
        return ends;
    }

    static boolean overlapsAlong(CircWire first, CircWire second) {
        if (WireGeometry.isHorizontal(first)) {
            if (first.from().y() != second.from().y() || !WireGeometry.isHorizontal(second)) return false;
            int low = Math.max(Math.min(first.from().x(), first.to().x()), Math.min(second.from().x(), second.to().x()));
            int high = Math.min(Math.max(first.from().x(), first.to().x()), Math.max(second.from().x(), second.to().x()));
            return high > low;
        }
        if (first.from().x() != second.from().x() || WireGeometry.isHorizontal(second)) return false;
        int low = Math.max(Math.min(first.from().y(), first.to().y()), Math.min(second.from().y(), second.to().y()));
        int high = Math.min(Math.max(first.from().y(), first.to().y()), Math.max(second.from().y(), second.to().y()));
        return high > low;
    }

    private static int cost(List<GridPoint> path, Request request) {
        int total = 0;
        for (int index = 0; index + 1 < path.size(); index++) {
            GridPoint from = path.get(index);
            GridPoint to = path.get(index + 1);
            int length = Math.abs(to.x() - from.x()) + Math.abs(to.y() - from.y());
            total += STEP_COST * (length / GRID);
            if (index > 0) total += BEND_COST;
            int direction = directionOf(from, to);
            for (int step = 1; step <= length / GRID; step++) {
                GridPoint cell = new GridPoint(from.x() + DIRECTION_X[direction] * step * GRID, from.y() + DIRECTION_Y[direction] * step * GRID);
                if (!cell.equals(request.goal()) && insideAnyBody(cell, request.bodies())) total += BODY_COST;
            }
        }
        if (request.leaveStart() != ANY && directionOf(path.get(0), path.get(1)) != request.leaveStart()) total += SIDEWAYS_COST;
        int last = path.size() - 1;
        if (request.enterGoal() != ANY && directionOf(path.get(last - 1), path.get(last)) != request.enterGoal()) total += SIDEWAYS_COST;
        return total;
    }

    private static boolean insideAnyBody(GridPoint point, Collection<Box> bodies) {
        for (Box body : bodies) {
            if (point.x() > body.x() && point.x() < body.right() && point.y() > body.y() && point.y() < body.bottom()) return true;
        }
        return false;
    }

    private static List<CircWire> toWires(List<GridPoint> path) {
        List<CircWire> wires = new ArrayList<>();
        for (int index = 0; index + 1 < path.size(); index++) wires.add(new CircWire(path.get(index), path.get(index + 1)));
        return wires;
    }

    private static List<GridPoint> search(Request request) {
        GridPoint start = request.start();
        GridPoint goal = request.goal();
        if (Math.floorMod(goal.x() - start.x(), GRID) != 0 || Math.floorMod(goal.y() - start.y(), GRID) != 0) return null;
        int left = Math.min(start.x(), goal.x()) - MARGIN;
        int top = Math.min(start.y(), goal.y()) - MARGIN;
        int columns = (Math.max(start.x(), goal.x()) + MARGIN - left) / GRID + 1;
        int rows = (Math.max(start.y(), goal.y()) + MARGIN - top) / GRID + 1;
        if ((long) columns * rows > MAXIMUM_CELLS) return null;
        Grid grid = new Grid(left, top, columns, rows, start);
        grid.mark(request.obstacles(), request.blocked(), request.bodies(), start, goal);
        columns = grid.columns;
        rows = grid.rows;

        int cells = columns * rows;
        int[] cost = new int[cells * 4];
        int[] previous = new int[cells * 4];
        Arrays.fill(cost, Integer.MAX_VALUE);
        Arrays.fill(previous, -1);
        int startCell = grid.cell(start);
        int goalCell = grid.cell(goal);
        PriorityQueue<int[]> queue = new PriorityQueue<>((first, second) -> Integer.compare(first[2], second[2]));
        int startState = startCell * 4;
        cost[startState] = 0;
        queue.add(new int[]{startCell, 0, 0});
        int best = -1;
        while (!queue.isEmpty()) {
            int[] entry = queue.poll();
            int cell = entry[0];
            int direction = entry[1];
            int state = cell * 4 + direction;
            if (entry[2] != cost[state]) continue;
            if (cell == goalCell) {
                best = state;
                break;
            }
            int column = cell % columns;
            int row = cell / columns;
            for (int next = 0; next < 4; next++) {
                boolean atStart = cell == startCell;
                if (!atStart && next == (direction + 2) % 4) continue;
                boolean bending = next != direction && !atStart;
                if (bending && grid.onWire[cell]) continue;
                int nextColumn = column + DIRECTION_X[next];
                int nextRow = row + DIRECTION_Y[next];
                if (nextColumn < 0 || nextRow < 0 || nextColumn >= columns || nextRow >= rows) continue;
                int nextCell = nextRow * columns + nextColumn;
                if (grid.blocked[nextCell] && nextCell != goalCell) continue;
                if (grid.runsAlongWire(cell, nextCell, next)) continue;
                int stepCost = cost[state] + STEP_COST + (bending ? BEND_COST : 0)
                        + (grid.insideBody[nextCell] && nextCell != goalCell ? BODY_COST : 0)
                        + (atStart && request.leaveStart() != ANY && next != request.leaveStart() ? SIDEWAYS_COST : 0)
                        + (nextCell == goalCell && request.enterGoal() != ANY && next != request.enterGoal() ? SIDEWAYS_COST : 0);
                int nextState = nextCell * 4 + next;
                if (stepCost < cost[nextState]) {
                    cost[nextState] = stepCost;
                    previous[nextState] = state;
                    queue.add(new int[]{nextCell, next, stepCost});
                }
            }
        }
        if (best < 0) return null;
        List<GridPoint> path = new ArrayList<>();
        path.add(goal);
        int laterDirection = best % 4;
        int state = previous[best];
        while (state >= 0) {
            int cell = state / 4;
            int direction = state % 4;
            if (previous[state] < 0) break;
            if (direction != laterDirection) path.add(grid.point(cell));
            laterDirection = direction;
            state = previous[state];
        }
        path.add(start);
        java.util.Collections.reverse(path);
        return path;
    }

    private static final class Grid {
        final int left;
        final int top;
        final int columns;
        final int rows;
        final boolean[] blocked;
        final boolean[] onWire;
        final boolean[] insideBody;
        final boolean[] horizontalWireToRight;
        final boolean[] verticalWireDown;

        Grid(int left, int top, int columns, int rows, GridPoint anchor) {
            int offsetX = Math.floorMod(anchor.x(), GRID);
            int offsetY = Math.floorMod(anchor.y(), GRID);
            this.left = left - Math.floorMod(left - offsetX, GRID);
            this.top = top - Math.floorMod(top - offsetY, GRID);
            this.columns = columns + 1;
            this.rows = rows + 1;
            int cells = this.columns * this.rows;
            blocked = new boolean[cells];
            onWire = new boolean[cells];
            insideBody = new boolean[cells];
            horizontalWireToRight = new boolean[cells];
            verticalWireDown = new boolean[cells];
        }

        int cell(GridPoint point) {
            return ((point.y() - top) / GRID) * columns + (point.x() - left) / GRID;
        }

        GridPoint point(int cell) {
            return new GridPoint(left + (cell % columns) * GRID, top + (cell / columns) * GRID);
        }

        private int cellOrMinusOne(int x, int y) {
            if (Math.floorMod(x - left, GRID) != 0 || Math.floorMod(y - top, GRID) != 0) return -1;
            if (x < left || y < top) return -1;
            int column = (x - left) / GRID;
            int row = (y - top) / GRID;
            if (column >= columns || row >= rows) return -1;
            return row * columns + column;
        }

        void mark(Collection<CircWire> obstacles, Set<GridPoint> blockedPoints, Collection<Box> bodies, GridPoint start, GridPoint goal) {
            Set<GridPoint> ends = new HashSet<>(blockedPoints);
            for (CircWire wire : obstacles) {
                ends.add(wire.from());
                ends.add(wire.to());
                boolean horizontal = WireGeometry.isHorizontal(wire);
                int fixedCoordinate = horizontal ? wire.from().y() : wire.from().x();
                int low = horizontal ? Math.min(wire.from().x(), wire.to().x()) : Math.min(wire.from().y(), wire.to().y());
                int high = horizontal ? Math.max(wire.from().x(), wire.to().x()) : Math.max(wire.from().y(), wire.to().y());
                int origin = horizontal ? left : top;
                int firstAligned = low + Math.floorMod(origin - low, GRID);
                for (int position = firstAligned; position <= high; position += GRID) {
                    int cell = horizontal ? cellOrMinusOne(position, fixedCoordinate) : cellOrMinusOne(fixedCoordinate, position);
                    if (cell < 0) continue;
                    onWire[cell] = true;
                    if (position + GRID <= high) {
                        if (horizontal) horizontalWireToRight[cell] = true;
                        else verticalWireDown[cell] = true;
                    }
                }
            }
            for (GridPoint end : ends) {
                if (end.equals(start) || end.equals(goal)) continue;
                int cell = cellOrMinusOne(end.x(), end.y());
                if (cell >= 0) blocked[cell] = true;
            }
            for (Box body : bodies) {
                int firstX = body.x() + 1 + Math.floorMod(left - body.x() - 1, GRID);
                int firstY = body.y() + 1 + Math.floorMod(top - body.y() - 1, GRID);
                for (int y = Math.max(firstY, top); y < body.bottom() && y < top + rows * GRID; y += GRID) {
                    for (int x = Math.max(firstX, left); x < body.right() && x < left + columns * GRID; x += GRID) {
                        int cell = cellOrMinusOne(x, y);
                        if (cell >= 0) insideBody[cell] = true;
                    }
                }
            }
        }

        boolean runsAlongWire(int from, int to, int direction) {
            return switch (direction) {
                case EAST -> horizontalWireToRight[from];
                case WEST -> horizontalWireToRight[to];
                case SOUTH -> verticalWireDown[from];
                default -> verticalWireDown[to];
            };
        }
    }
}
