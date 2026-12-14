package io.github.itgourmand.logicraft.engine.editor.ui;

import io.github.itgourmand.logicraft.engine.catalog.MinimalVariant;
import io.github.itgourmand.logicraft.engine.circ.CircFormatException;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.editor.AttributeSpec;
import io.github.itgourmand.logicraft.engine.editor.Box;
import io.github.itgourmand.logicraft.engine.editor.CircuitDocument;
import io.github.itgourmand.logicraft.engine.editor.ComponentKind;
import io.github.itgourmand.logicraft.engine.editor.ComponentGeometry;
import io.github.itgourmand.logicraft.engine.editor.ComponentPalette;
import io.github.itgourmand.logicraft.engine.editor.LiveCircuit;
import io.github.itgourmand.logicraft.engine.editor.ProjectModel;
import io.github.itgourmand.logicraft.engine.editor.TwoPointOutput;
import io.github.itgourmand.logicraft.engine.editor.WireGeometry;
import io.github.itgourmand.logicraft.engine.editor.WireNormalizer;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages.LiveSnapshot;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages.OpenProject;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.project.CircuitFileImport;
import io.github.itgourmand.logicraft.engine.simulation.LocationReading;
import io.github.itgourmand.logicraft.engine.simulation.PinDescriptor;
import io.github.itgourmand.logicraft.engine.simulation.SubcircuitPortLayout;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class EditorView implements ScreenView {
    public enum Tool {EDIT, POKE}

    public enum SimulationMode {WORLD, TEST}

    private enum Drag {NONE, PAN, MOVE, RUBBER_BAND, WIRE, SIDEBAR}

    private enum RowType {HEADER, PORT, ATTRIBUTE, CATEGORY, KIND, MODULES, MODULE, NEW_MODULE}

    private record Row(RowType type, int height, String text, Object target) {
    }

    private record Button(String id, String icon, int x, int y, int size) {
        boolean contains(double pointX, double pointY) {
            return pointX >= x && pointX < x + size && pointY >= y && pointY < y + size;
        }
    }

    private record PortEntry(String name, boolean input, int width, GridPoint location, boolean labelled) {
        boolean duplicated() {
            return labelled && name.contains("@");
        }
    }

    static final int TOOLBAR_HEIGHT = 18;
    private static final int STATUS_DOT = 4;
    private static final int IO_TEXTURE_SIZE = 16;
    private static final int BUTTON_SIZE = 15;
    private static final long BANNER_MILLIS = 4000;
    private static final long CONFIRM_MILLIS = 4000;
    static final int GAME_TICKS_PER_SECOND = 20;
    private static final int[] TEST_TICKS_PER_SECOND = {1, 2, 5, 10, GAME_TICKS_PER_SECOND};
    private static final int MAXIMUM_TICKS_CAUGHT_UP_IN_ONE_FRAME = 4;

    private final EditorHost host;
    private ProjectModel project;
    private String projectId = "";
    private String projectName = "";
    private String module = ProjectModel.MAIN;
    private final java.util.Deque<String> trail = new java.util.ArrayDeque<>();
    private CircuitDocument document;
    private LiveCircuit localSimulation = new LiveCircuit();
    private Viewport viewport = new Viewport();
    private final Map<String, Viewport> viewportsByModule = new HashMap<>();

    private String syncedHash;
    private EditorMessages.CoreStatus coreStatus;
    private String coreFailure;
    private LiveSnapshot worldSnapshot;
    private SimulationMode simulationMode = SimulationMode.WORLD;

    private Tool tool = Tool.EDIT;
    private ComponentKind placingKind;
    private String placingModule;
    private boolean modulesCollapsed;
    private final LinkedHashSet<CircComponent> selectedComponents = new LinkedHashSet<>();
    private final LinkedHashSet<CircWire> selectedWires = new LinkedHashSet<>();
    private CircuitDocument.State clipboard;

    private int width;
    private int height;
    private int screenWidth;
    private int screenHeight;
    private int frameX;
    private int frameY;
    private int sidebarWidth;
    private int attributeValueLeft = 60;
    private boolean laidOut;
    private final List<Button> buttons = new ArrayList<>();
    private List<Row> rows = List.of();
    private int sidebarScroll;
    private int sidebarContentHeight;
    private final Set<ComponentKind.Category> collapsedCategories = EnumSet.of(ComponentKind.Category.ARITHMETIC, ComponentKind.Category.MEMORY,
            ComponentKind.Category.INPUT_OUTPUT, ComponentKind.Category.PLEXERS);

    private Drag drag = Drag.NONE;
    private int dragButton;
    private double dragStartX;
    private double dragStartY;
    private double lastMouseX;
    private double lastMouseY;
    private boolean dragMoved;
    private GridPoint wireStart;
    private Boolean wireHorizontalFirst;
    private GridPoint dragGridStart;
    private boolean wireWasSelectedOnPress;

    private TextInput textInput;
    private Object textTarget;
    private String banner = "";
    private int bannerColor = EditorColors.PANEL_TEXT;
    private long bannerUntil;
    private String pendingConfirm;
    private long pendingConfirmUntil;
    private final GuidePanel guide;
    private SettingsView settings;
    private List<String> openDialogFiles;
    private int openDialogScroll;

    private boolean autoTick;
    private int autoTickIndex = TEST_TICKS_PER_SECOND.length - 1;
    private long lastTickMillis;
    private long now = System.currentTimeMillis();

    private long cachedRevision = -1;
    private CircuitDocument.MovePlan cachedMovePlan;
    private GridPoint cachedMoveDelta;
    private long cachedMoveRevision = -1;
    private Map<GridPoint, Integer> cachedEndpointUse = Map.of();
    private List<PortEntry> cachedPorts = List.of();

    private static final long AUTOSAVE_DELAY_MILLIS = 700;
    private static final long SAVE_TIMEOUT_MILLIS = 10_000;
    private static final Object MODULE_NAME_TARGET = new Object();
    private final EditorPreferences preferences;
    private boolean testChosenByUser;
    private long lastEditMillis;
    private long savingSinceMillis;
    private boolean savingAutomatically;
    private long autosaveRefusedRevision = -1;

    public EditorView(EditorHost host, OpenProject opened) {
        this.host = host;
        this.preferences = host.preferences();
        this.guide = new GuidePanel(host);
        loadFromServer(opened);
    }

    private void loadFromServer(OpenProject opened) {
        projectId = opened.projectId();
        projectName = opened.projectName();
        syncedHash = opened.projectHash();
        coreStatus = opened.status();
        coreFailure = opened.failure();
        try {
            project = ProjectModel.open(opened.modules());
        } catch (CircFormatException unreadable) {
            project = ProjectModel.empty();
            unreadableProjectReason = String.valueOf(unreadable.getMessage());
        }
        module = ProjectModel.MAIN;
        document = project.document(module);
        selectedComponents.clear();
        selectedWires.clear();
        laidOut = false;
        if (syncedHash.isEmpty()) simulationMode = SimulationMode.TEST;
    }

    public void acceptLiveSnapshot(LiveSnapshot snapshot) {
        boolean coreRunsAnotherCircuit = !snapshot.projectHash().isEmpty() && !syncedHash.isEmpty()
                && !snapshot.projectHash().equals(syncedHash) && savingRevision < 0;
        if (coreRunsAnotherCircuit && !snapshot.projectHash().equals(announcedForeignHash)) {
            announcedForeignHash = snapshot.projectHash();
            showBanner(host.translate("logicraft.editor.banner.changed_elsewhere"), EditorColors.PANEL_WARNING);
        }
        worldSnapshot = snapshot;
        coreStatus = snapshot.status();
        coreFailure = snapshot.failure();
    }

    private String announcedForeignHash = "";
    // Set when the project's files could not be read: the editor then shows an empty circuit that must never replace them.
    private String unreadableProjectReason;

    public void acceptSaveResult(boolean accepted, String circuitHash, String message) {
        long savedRevision = savingRevision;
        boolean automatic = savingAutomatically;
        savingRevision = -1;
        savingAutomatically = false;
        if (accepted) {
            syncedHash = circuitHash;
            if (savedRevision == project.version()) project.markSaved();
            if (!testChosenByUser && inMain()) simulationMode = SimulationMode.WORLD;
        } else {
            autosaveRefusedRevision = savedRevision;
            showBanner(host.translate("logicraft.editor.banner.save_failed", message), EditorColors.PANEL_ERROR);
        }
    }

    public void showMessage(String message, boolean error) {
        showBanner(message, error ? EditorColors.PANEL_ERROR : EditorColors.PANEL_TEXT);
    }

    private long savingRevision = -1;

    public void resize(int newWidth, int newHeight) {
        screenWidth = newWidth;
        screenHeight = newHeight;
        if (preferences.fullscreen()) {
            frameX = 0;
            frameY = 0;
        } else {
            frameX = Math.max(8, Math.min(64, Math.round(newWidth * 0.05f)));
            frameY = Math.max(6, Math.min(40, Math.round(newHeight * 0.06f)));
        }
        width = newWidth - 2 * frameX;
        height = newHeight - 2 * frameY;
        sidebarWidth = Math.max(100, Math.min(150, width / 4));
        layoutButtons();
        if (!laidOut) {
            fitToContent();
            laidOut = true;
        }
    }

    private int canvasLeft() {
        return sidebarWidth;
    }

    private int canvasTop() {
        return TOOLBAR_HEIGHT;
    }

    private int canvasRight() {
        return width;
    }

    private int canvasBottom() {
        return height;
    }

    private void layoutButtons() {
        buttons.clear();
        int x = 3;
        int y = (TOOLBAR_HEIGHT - BUTTON_SIZE) / 2;
        for (String[] group : new String[][]{{"save", "up"}, {"new", "open"}, {"edit", "poke"}, {"undo", "redo"}, {"rotate", "delete"}, {"world", "step", "play"}}) {
            for (String id : group) {
                buttons.add(new Button(id, id, x, y, BUTTON_SIZE));
                x += BUTTON_SIZE + 1;
            }
            x += 5;
        }
        int right = width - 3 - BUTTON_SIZE;
        for (String id : new String[]{"close", "fullscreen", "guide", "settings", "fit", "plus"}) {
            buttons.add(new Button(id, id.equals("guide") ? "help" : id, right, y, BUTTON_SIZE));
            right -= BUTTON_SIZE + 1;
        }
        right -= 30;
        buttons.add(new Button("minus", "minus", right, y, BUTTON_SIZE));
    }

    private void fitToContent() {
        Box content = contentBounds();
        viewport.fit(content, canvasRight() - canvasLeft(), canvasBottom() - canvasTop());
    }

    private Box contentBounds() {
        Box content = null;
        for (CircComponent component : document.components()) {
            Box bounds = document.boundsOf(component);
            content = content == null ? bounds : content.union(bounds);
        }
        for (CircWire wire : document.wires()) {
            Box bounds = WireGeometry.bounds(wire);
            content = content == null ? bounds : content.union(bounds);
        }
        return content;
    }

    private boolean inMain() {
        return module.equals(ProjectModel.MAIN);
    }

    private boolean showsWorld() {
        return inMain() && simulationMode == SimulationMode.WORLD && worldSnapshot != null && !project.isModified()
                && !syncedHash.isEmpty() && Objects.equals(worldSnapshot.projectHash(), syncedHash);
    }

    private LocationReading reading(GridPoint point) {
        if (showsWorld()) return worldSnapshot.reading(point);
        return localSimulation.readLocation(point);
    }

    private void enterTestMode(boolean announce) {
        testChosenByUser = true;
        if (simulationMode == SimulationMode.TEST) return;
        boolean wasWorld = showsWorld();
        LiveSnapshot snapshot = worldSnapshot;
        simulationMode = SimulationMode.TEST;
        localSimulation.rebuildIfNeeded(document);
        if (wasWorld && snapshot != null) {
            for (PinDescriptor pin : localSimulation.inputPins()) {
                LocationReading worldValue = snapshot.reading(pin.location());
                if (worldValue.kind() == LocationReading.Kind.VALUE && worldValue.value().width() == pin.width()) localSimulation.setInput(pin, worldValue.value());
            }
        }
    }

    private void toggleSimulationMode() {
        if (simulationMode == SimulationMode.TEST) {
            simulationMode = SimulationMode.WORLD;
            testChosenByUser = false;
            if (!showsWorld()) {
                showBanner(host.translate(!inMain() ? "logicraft.editor.banner.world_in_module"
                                : project.isModified() ? "logicraft.editor.banner.world_needs_save" : "logicraft.editor.banner.world_unavailable"),
                        EditorColors.PANEL_WARNING);
            }
        } else {
            enterTestMode(true);
        }
    }

    private void refreshCaches() {
        if (cachedRevision == document.revision()) return;
        cachedRevision = document.revision();
        Map<GridPoint, Integer> use = new HashMap<>(WireNormalizer.endpointCounts(document.wires()));
        for (GridPoint port : document.allPorts()) if (use.containsKey(port)) use.merge(port, 1, Integer::sum);
        cachedEndpointUse = Map.copyOf(use);
        localSimulation.rebuildIfNeeded(document);
        cachedPorts = buildPortEntries();
        selectedComponents.retainAll(new LinkedHashSet<>(document.components()));
        selectedWires.retainAll(new LinkedHashSet<>(document.wires()));
    }

    private List<PortEntry> buildPortEntries() {
        List<PortEntry> entries = new ArrayList<>();
        if (localSimulation.isRunning()) {
            for (PinDescriptor pin : localSimulation.inputPins()) entries.add(portEntry(pin));
            for (PinDescriptor pin : localSimulation.outputPins()) entries.add(portEntry(pin));
            return entries;
        }
        for (boolean inputs : new boolean[]{true, false}) {
            for (CircComponent component : document.components()) {
                ComponentKind kind = ComponentPalette.kindOf(component);
                if (kind == null || !kind.isPin() || (kind == ComponentPalette.INPUT_PIN) != inputs) continue;
                String label = component.attributes().getOrDefault("label", "").trim();
                int pinWidth = parseInt(component.attributes().getOrDefault("width", "1"), 1);
                String name = label.isEmpty() ? "pin@" + component.location().x() + "," + component.location().y() : label;
                entries.add(new PortEntry(name, inputs, pinWidth, component.location(), !label.isEmpty()));
            }
        }
        return entries;
    }

    private PortEntry portEntry(PinDescriptor pin) {
        return new PortEntry(pin.name(), pin.isInput(), pin.width(), pin.location(), !pin.name().startsWith("pin@"));
    }

    // Ticks are counted from the time that really passed, so the test keeps the game's 20 ticks per second at any frame rate.
    private void advanceClock() {
        if (!autoTick || showsWorld()) {
            lastTickMillis = now;
            return;
        }
        long interval = 1000L / TEST_TICKS_PER_SECOND[autoTickIndex];
        long due = (now - lastTickMillis) / interval;
        if (due > MAXIMUM_TICKS_CAUGHT_UP_IN_ONE_FRAME) {
            due = MAXIMUM_TICKS_CAUGHT_UP_IN_ONE_FRAME;
            lastTickMillis = now - due * interval;
        }
        for (long tick = 0; tick < due; tick++) localSimulation.tick();
        lastTickMillis += due * interval;
    }

    public void render(Painter screen, int mouseX, int mouseY, long nowMillis) {
        if (settings == null) {
            renderEditor(screen, mouseX, mouseY, nowMillis);
            return;
        }
        renderEditor(screen, -1, -1, nowMillis);
        settings.resize(screenWidth, screenHeight);
        settings.render(screen, mouseX, mouseY, nowMillis);
    }

    private void renderEditor(Painter screen, int mouseX, int mouseY, long nowMillis) {
        if (frameX == 0 && frameY == 0) {
            renderInFrame(screen, mouseX, mouseY, nowMillis);
            return;
        }
        int right = frameX + width;
        int bottom = frameY + height;
        screen.fill(0, 0, screenWidth, frameY - 1, EditorColors.BACKDROP);
        screen.fill(0, bottom + 1, screenWidth, screenHeight, EditorColors.BACKDROP);
        screen.fill(0, frameY - 1, frameX - 1, bottom + 1, EditorColors.BACKDROP);
        screen.fill(right + 1, frameY - 1, screenWidth, bottom + 1, EditorColors.BACKDROP);
        screen.fill(frameX - 1, frameY - 1, right + 1, bottom + 1, EditorColors.PANEL_BORDER);
        renderInFrame(new OffsetPainter(screen, frameX, frameY), mouseX - frameX, mouseY - frameY, nowMillis);
    }

    private void renderInFrame(Painter painter, int mouseX, int mouseY, long nowMillis) {
        now = nowMillis;
        viewport.usePixelsPerScreenUnit(painter.realPixelsPerUnit());
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        refreshCaches();
        advanceClock();
        autosaveIfDue();
        rows = buildRows(painter);

        painter.fill(0, 0, width, height, EditorColors.PANEL);
        renderCanvas(painter, mouseX, mouseY);
        renderSidebar(painter, mouseX, mouseY);
        renderToolbar(painter, mouseX, mouseY);
        if (guide.isOpen()) guide.render(painter, canvasLeft(), canvasTop(), canvasRight(), canvasBottom(), mouseX, mouseY);
        renderBanner(painter);
        if (openDialogFiles != null) renderOpenDialog(painter, mouseX, mouseY);
        renderTooltip(painter, mouseX, mouseY);
    }

    private void renderCanvas(Painter painter, int mouseX, int mouseY) {
        int left = canvasLeft();
        int top = canvasTop();
        painter.fill(left, top, canvasRight(), canvasBottom(), EditorColors.CANVAS);
        painter.pushClip(left, top, canvasRight(), canvasBottom());
        painter.pushTransform(left + viewport.offsetX(), top + viewport.offsetY(), viewport.zoom());
        CircuitPainter circuit = new CircuitPainter(painter, this::reading, 1f / viewport.zoom());

        drawGrid(painter);
        CircuitDocument.MovePlan movePlan = null;
        if (drag == Drag.MOVE && dragMoved) {
            GridPoint delta = moveDelta(mouseX, mouseY);
            if (!delta.equals(cachedMoveDelta) || cachedMoveRevision != document.revision() || cachedMovePlan == null) {
                cachedMovePlan = document.planMove(selectedComponents, selectedWires, delta.x(), delta.y());
                cachedMoveDelta = delta;
                cachedMoveRevision = document.revision();
            }
            movePlan = cachedMovePlan;
        } else {
            cachedMovePlan = null;
        }
        circuit.wires(movePlan == null ? document.wires() : movePlan.keptWires(), cachedEndpointUse, selectedWires);
        Box visible = visibleGridArea();
        for (CircComponent component : document.components()) {
            boolean moving = movePlan != null && movePlan.components().containsKey(component);
            if (moving || !document.boundsOf(component).intersects(visible)) continue;
            if (selectedComponents.contains(component)) {
                Box highlight = document.boundsOf(component).expand(3);
                circuit.solid(highlight, EditorColors.SELECTION_FILL);
                circuit.outline(highlight, 1, EditorColors.SELECTION);
            }
            circuit.component(document, component, false, component.name());
        }
        if (movePlan != null) {
            for (CircWire wire : movePlan.addedWires()) circuit.wirePreview(List.of(wire.from(), wire.to()), EditorColors.GHOST);
            for (CircComponent moved : movePlan.components().values()) {
                circuit.component(document, moved, true, moved.name());
                if (movePlan.blocked() && CircuitDocument.takesRoom(moved)) markBlocked(circuit, document.boundsOf(moved));
            }
        }
        if (drag == Drag.WIRE && wireStart != null) {
            CircuitDocument.WireEdit edit = wireEdit(mouseX, mouseY);
            for (CircWire piece : edit.erased()) circuit.wirePreview(List.of(piece.from(), piece.to()), EditorColors.CANVAS);
            for (CircWire piece : edit.erased()) circuit.wirePreview(List.of(piece.from(), piece.to()), EditorColors.RETRACT);
            if (edit.drawn().size() >= 2) circuit.wirePreview(reachingOutputTips(edit.drawn()), EditorColors.HOVER);
        }
        if (isPlacing() && insideCanvas(mouseX, mouseY) && openDialogFiles == null && !guide.isOpen()) {
            CircComponent ghost = placingCandidate(placingLocation(gridX(mouseX), gridY(mouseY)));
            circuit.component(document, ghost, true, ghost.name());
            if (document.findOverlap(List.of(ghost), List.of()) != null) markBlocked(circuit, document.boundsOf(ghost));
        }
        if (drag == Drag.NONE && !isPlacing() && tool == Tool.EDIT && insideCanvas(mouseX, mouseY)) {
            CircComponent underMouse = componentAt(gridX(mouseX), gridY(mouseY));
            GridPoint hovered = connectionPointNear(gridX(mouseX), gridY(mouseY), underMouse == null ? pickRadius() : Math.min(pickRadius(), 6));
            if (hovered != null) {
                circuit.outline(new Box(hovered.x() - 5, hovered.y() - 5, 10, 10), 1, EditorColors.HOVER);
            }
        }
        painter.popTransform();
        if (drag == Drag.RUBBER_BAND) {
            int x0 = (int) Math.min(dragStartX, mouseX);
            int y0 = (int) Math.min(dragStartY, mouseY);
            int x1 = (int) Math.max(dragStartX, mouseX);
            int y1 = (int) Math.max(dragStartY, mouseY);
            painter.fill(x0, y0, x1, y1, EditorColors.SELECTION_FILL);
            painter.fill(x0, y0, x1, y0 + 1, EditorColors.SELECTION);
            painter.fill(x0, y1 - 1, x1, y1, EditorColors.SELECTION);
            painter.fill(x0, y0, x0 + 1, y1, EditorColors.SELECTION);
            painter.fill(x1 - 1, y0, x1, y1, EditorColors.SELECTION);
        }
        painter.popClip();
    }

    private static void markBlocked(CircuitPainter circuit, Box body) {
        circuit.solid(body, EditorColors.BLOCKED_FILL);
        circuit.outline(body, 1, EditorColors.BLOCKED_EDGE);
    }

    private static final int MAXIMUM_GRID_DOTS = 16000;

    private void drawGrid(Painter painter) {
        float zoom = viewport.zoom();
        double minX = viewport.toGridX(canvasLeft(), canvasLeft());
        double maxX = viewport.toGridX(canvasRight(), canvasLeft());
        double minY = viewport.toGridY(canvasTop(), canvasTop());
        double maxY = viewport.toGridY(canvasBottom(), canvasTop());
        int step = 10;
        for (int candidate : new int[]{10, 20, 50, 100, 200, 500, 1000}) {
            step = candidate;
            boolean spacedEnough = candidate * zoom >= 3;
            boolean fewEnough = ((maxX - minX) / candidate + 1) * ((maxY - minY) / candidate + 1) <= MAXIMUM_GRID_DOTS;
            if (spacedEnough && fewEnough) break;
        }
        float half = (zoom >= 1.5f ? 2f : 1f) / zoom / 2f;
        int startX = (int) Math.floor(minX / step) * step;
        int startY = (int) Math.floor(minY / step) * step;
        for (int y = startY; y <= maxY + step; y += step) {
            for (int x = startX; x <= maxX + step; x += step) {
                painter.fill(x - half, y - half, x + half, y + half, EditorColors.GRID_DOT);
            }
        }
    }

    private void renderToolbar(Painter painter, int mouseX, int mouseY) {
        painter.fill(0, 0, width, TOOLBAR_HEIGHT, EditorColors.PANEL_LIGHT);
        painter.fill(0, TOOLBAR_HEIGHT - 1, width, TOOLBAR_HEIGHT, EditorColors.PANEL_BORDER);
        for (Button button : buttons) {
            boolean active = isButtonActive(button.id());
            boolean enabled = isButtonEnabled(button.id());
            boolean hovered = button.contains(mouseX, mouseY);
            int background = active ? EditorColors.PANEL_ACTIVE : hovered && enabled ? EditorColors.PANEL_HOVER : 0;
            if (background != 0) painter.fill(button.x(), button.y(), button.x() + button.size(), button.y() + button.size(), background);
            String icon = button.id().equals("play") && autoTick ? "pause"
                    : button.id().equals("world") && simulationMode == SimulationMode.TEST ? "test"
                    : button.id().equals("fullscreen") && preferences.fullscreen() ? "windowed" : button.icon();
            Icons.draw(painter, icon, button.x() + 3, button.y() + 3, enabled ? EditorColors.PANEL_TEXT : EditorColors.PANEL_TEXT_DIM);
        }
        Button minus = button("minus");
        Button plus = button("plus");
        if (minus != null && plus != null) {
            String zoom = viewport.zoomPercent() + "%";
            int center = (minus.x() + minus.size() + plus.x()) / 2;
            painter.text(zoom, center - painter.textWidth(zoom) / 2, (TOOLBAR_HEIGHT - painter.lineHeight()) / 2 + 1, EditorColors.PANEL_TEXT_DIM);
        }
        int[] dot = statusDot();
        painter.fill(dot[0] - 1, dot[1] - 1, dot[2] + 1, dot[3] + 1, EditorColors.PANEL_LIGHT);
        painter.fill(dot[0], dot[1], dot[2], dot[3], simulationStatusColor());
        Button play = button("play");
        int nameLeft = play.x() + play.size() + 8;
        int nameRight = minus == null ? width : minus.x() - 6;
        if (textTarget == MODULE_NAME_TARGET && textInput != null) {
            textInput.draw(painter, nameLeft, 2, Math.max(40, nameRight - nameLeft), TOOLBAR_HEIGHT - 4, EditorColors.PANEL_TEXT);
        } else if (nameRight - nameLeft > 20) {
            String name = breadcrumb(painter, nameRight - nameLeft);
            painter.pushClip(nameLeft, 0, nameRight, TOOLBAR_HEIGHT);
            painter.text(name, nameLeft, (TOOLBAR_HEIGHT - painter.lineHeight()) / 2 + 1, project.isModified() ? EditorColors.PANEL_WARNING : EditorColors.PANEL_TEXT);
            painter.popClip();
        }
    }

    private String breadcrumb(Painter painter, int maximumWidth) {
        List<String> steps = new ArrayList<>();
        steps.add(projectName);
        List<String> modules = new ArrayList<>(trail);
        java.util.Collections.reverse(modules);
        modules.add(module);
        for (String step : modules) if (!step.equals(ProjectModel.MAIN)) steps.add(step);
        String suffix = project.isModified() ? " •" : "";
        for (int first = 0; first < steps.size(); first++) {
            String text = (first == 0 ? "" : "… › ") + String.join(" › ", steps.subList(first, steps.size())) + suffix;
            if (painter.textWidth(text) <= maximumWidth) return text;
        }
        return TextFitting.shortened(painter, steps.get(steps.size() - 1) + suffix, maximumWidth);
    }

    private int[] statusDot() {
        Button world = button("world");
        int right = world.x() + world.size();
        return new int[]{right - STATUS_DOT, world.y(), right, world.y() + STATUS_DOT};
    }

    private String moduleLabel(String name) {
        return name.equals(ProjectModel.MAIN) ? host.translate("logicraft.editor.module.main") : name;
    }

    private boolean isButtonActive(String id) {
        return switch (id) {
            case "edit" -> tool == Tool.EDIT && !isPlacing();
            case "poke" -> tool == Tool.POKE;
            case "world" -> showsWorld();
            case "play" -> autoTick;
            case "guide" -> guide.isOpen();
            case "settings" -> settings != null;
            case "fullscreen" -> preferences.fullscreen();
            default -> false;
        };
    }

    private boolean isButtonEnabled(String id) {
        return switch (id) {
            case "undo" -> document.canUndo();
            case "redo" -> document.canRedo();
            case "rotate", "delete" -> !selectedComponents.isEmpty() || (id.equals("delete") && !selectedWires.isEmpty());
            case "step", "play" -> !showsWorld();
            case "up" -> !inMain();
            default -> true;
        };
    }

    private Button button(String id) {
        for (Button button : buttons) if (button.id().equals(id)) return button;
        return null;
    }

    private String simulationStatusText() {
        if (showsWorld()) {
            String state = switch (coreStatus) {
                case RUNNING -> host.translate("logicraft.status.running");
                case OSCILLATING -> host.translate("logicraft.status.oscillating");
                case FAILED -> host.translate("logicraft.status.failed");
                case EMPTY -> host.translate("logicraft.status.empty");
            };
            return host.translate("logicraft.editor.status.world", state);
        }
        String state = switch (localSimulation.status()) {
            case STABLE -> host.translate("logicraft.editor.status.stable");
            case OSCILLATING -> host.translate("logicraft.status.oscillating");
            case FAILED -> host.translate("logicraft.editor.status.error", shorten(localSimulation.failure(), 60));
        };
        String clock = autoTick ? " · " + host.translate("logicraft.editor.status.ticks_per_second", TEST_TICKS_PER_SECOND[autoTickIndex]) : "";
        String widths = hasWidthConflict() ? " · " + host.translate("logicraft.editor.status.width_conflict") : "";
        return host.translate("logicraft.editor.status.test", state) + clock + widths;
    }

    private boolean hasWidthConflict() {
        for (CircWire wire : document.wires()) {
            if (reading(wire.from()).kind() == LocationReading.Kind.WIDTH_CONFLICT) return true;
        }
        return false;
    }

    private int simulationStatusColor() {
        if (showsWorld()) {
            return switch (coreStatus) {
                case RUNNING -> EditorColors.PANEL_ACCENT;
                case EMPTY -> EditorColors.PANEL_TEXT_DIM;
                case OSCILLATING -> EditorColors.PANEL_WARNING;
                case FAILED -> EditorColors.PANEL_ERROR;
            };
        }
        if (hasWidthConflict()) return EditorColors.WIDTH_CONFLICT;
        return switch (localSimulation.status()) {
            case STABLE -> EditorColors.PANEL_ACTIVE;
            case OSCILLATING -> EditorColors.PANEL_WARNING;
            case FAILED -> EditorColors.PANEL_ERROR;
        };
    }

    private void showBanner(String message, int color) {
        banner = message;
        bannerColor = color;
        bannerUntil = now + BANNER_MILLIS;
    }

    private void renderBanner(Painter painter) {
        boolean temporary = !banner.isEmpty() && now <= bannerUntil;
        if (!temporary && unreadableProjectReason == null) return;
        String shown = temporary ? banner : host.translate("logicraft.project.error.unreadable", unreadableProjectReason);
        int color = temporary ? bannerColor : EditorColors.PANEL_ERROR;
        String text = TextFitting.shortened(painter, shown, canvasRight() - canvasLeft() - 20);
        int textWidth = painter.textWidth(text);
        int x = (canvasLeft() + canvasRight() - textWidth) / 2;
        int y = canvasTop() + 6;
        painter.fill(x - 6, y - 4, x + textWidth + 6, y + painter.lineHeight() + 3, EditorColors.BANNER);
        painter.fill(x - 6, y - 4, x - 4, y + painter.lineHeight() + 3, color);
        painter.text(text, x, y, color);
    }

    private List<Row> buildRows(Painter painter) {
        List<Row> built = new ArrayList<>();
        if (!cachedPorts.isEmpty()) {
            String portsTitle = inMain() ? host.translate("logicraft.editor.section.ports") : host.translate("logicraft.editor.section.module_pins", module);
            built.add(new Row(RowType.HEADER, 13, portsTitle, null));
            for (PortEntry port : cachedPorts) built.add(new Row(RowType.PORT, 20, port.name(), port));
        }
        ComponentKind sharedKind = sharedEditedKind();
        if (sharedKind != null && !sharedKind.editableAttributes().isEmpty()) {
            built.add(new Row(RowType.HEADER, 13, host.translate("logicraft.editor.section.attributes", host.translate(sharedKind.translationKey())), null));
            int widestName = 0;
            for (AttributeSpec spec : sharedKind.editableAttributes()) {
                built.add(new Row(RowType.ATTRIBUTE, 12, spec.name(), spec));
                widestName = Math.max(widestName, painter.textWidth(host.translate("logicraft.attribute." + spec.name())));
            }
            attributeValueLeft = Math.max(sidebarWidth * 2 / 5, Math.min(sidebarWidth * 3 / 5, 6 + widestName + 6));
        }
        built.add(new Row(RowType.HEADER, 13, host.translate("logicraft.editor.section.components"), null));
        built.add(new Row(RowType.MODULES, 12, host.translate("logicraft.editor.section.modules"), null));
        if (!modulesCollapsed) {
            for (String name : project.modules()) built.add(new Row(RowType.MODULE, 11, moduleLabel(name), name));
            built.add(new Row(RowType.NEW_MODULE, 11, host.translate("logicraft.editor.module.new"), null));
        }
        for (ComponentKind.Category category : ComponentKind.Category.values()) {
            built.add(new Row(RowType.CATEGORY, 12, host.translate("logicraft.category." + category.name().toLowerCase(Locale.ROOT)), category));
            if (collapsedCategories.contains(category)) continue;
            for (ComponentKind kind : ComponentPalette.kindsIn(category)) built.add(new Row(RowType.KIND, 11, host.translate(kind.translationKey()), kind));
        }
        int total = 0;
        for (Row row : built) total += row.height();
        sidebarContentHeight = total;
        int visible = canvasBottom() - canvasTop();
        sidebarScroll = Math.max(0, Math.min(sidebarScroll, Math.max(0, sidebarContentHeight - visible)));
        return built;
    }

    private ComponentKind sharedSelectedKind() {
        ComponentKind shared = sharedEditedKind();
        return shared == ComponentPalette.MODULE ? null : shared;
    }

    private ComponentKind sharedEditedKind() {
        if (selectedComponents.isEmpty()) return null;
        ComponentKind shared = null;
        for (CircComponent component : selectedComponents) {
            ComponentKind kind = ComponentPalette.editedKindOf(component);
            if (kind == null || (shared != null && shared != kind)) return null;
            shared = kind;
        }
        return shared;
    }

    private void renderSidebar(Painter painter, int mouseX, int mouseY) {
        int top = canvasTop();
        int bottom = canvasBottom();
        painter.fill(0, top, sidebarWidth, bottom, EditorColors.PANEL);
        painter.fill(sidebarWidth - 1, top, sidebarWidth, bottom, EditorColors.PANEL_BORDER);
        painter.pushClip(0, top, sidebarWidth - 1, bottom);
        int y = top - sidebarScroll;
        int textHeight = painter.lineHeight();
        for (Row row : rows) {
            int rowBottom = y + row.height();
            if (rowBottom >= top && y <= bottom) {
                boolean hovered = mouseX < sidebarWidth - 1 && mouseY >= Math.max(y, top) && mouseY < Math.min(rowBottom, bottom) && openDialogFiles == null;
                int textY = y + (row.height() - textHeight) / 2 + 1;
                switch (row.type()) {
                    case HEADER -> {
                        painter.fill(0, y, sidebarWidth - 1, rowBottom, EditorColors.PANEL_LIGHT);
                        painter.text(TextFitting.shortened(painter, row.text(), sidebarWidth - 8), 4, textY, EditorColors.PANEL_ACCENT);
                    }
                    case MODULES -> {
                        if (hovered) painter.fill(0, y, sidebarWidth - 1, rowBottom, EditorColors.PANEL_HOVER);
                        painter.text(modulesCollapsed ? "+" : "−", 4, textY, EditorColors.PANEL_TEXT_DIM);
                        painter.text(row.text(), 12, textY, EditorColors.PANEL_ACCENT);
                    }
                    case MODULE -> renderModuleRow(painter, (String) row.target(), row.text(), y, row.height(), hovered, mouseX);
                    case NEW_MODULE -> {
                        if (hovered) painter.fill(0, y, sidebarWidth - 1, rowBottom, EditorColors.PANEL_HOVER);
                        painter.text(TextFitting.shortened(painter, row.text(), sidebarWidth - 24), 18, textY, EditorColors.PANEL_ACCENT);
                    }
                    case PORT -> renderPortRow(painter, (PortEntry) row.target(), y, row.height());
                    case ATTRIBUTE -> renderAttributeRow(painter, (AttributeSpec) row.target(), y, row.height(), hovered);
                    case CATEGORY -> {
                        if (hovered) painter.fill(0, y, sidebarWidth - 1, rowBottom, EditorColors.PANEL_HOVER);
                        boolean collapsed = collapsedCategories.contains((ComponentKind.Category) row.target());
                        painter.text(collapsed ? "+" : "−", 4, textY, EditorColors.PANEL_TEXT_DIM);
                        painter.text(row.text(), 12, textY, EditorColors.PANEL_TEXT);
                    }
                    case KIND -> {
                        boolean placing = placingKind == row.target();
                        if (placing) painter.fill(0, y, sidebarWidth - 1, rowBottom, EditorColors.PANEL_ACTIVE);
                        else if (hovered) painter.fill(0, y, sidebarWidth - 1, rowBottom, EditorColors.PANEL_HOVER);
                        renderKindIcon(painter, (ComponentKind) row.target(), y, row.height());
                        painter.text(TextFitting.shortened(painter, row.text(), sidebarWidth - 24), 18, textY, EditorColors.PANEL_TEXT);
                    }
                }
            }
            y = rowBottom;
        }
        painter.popClip();
        if (sidebarContentHeight > bottom - top) {
            int track = bottom - top;
            int thumb = Math.max(12, track * track / sidebarContentHeight);
            int thumbTop = top + (track - thumb) * sidebarScroll / Math.max(1, sidebarContentHeight - track);
            painter.fill(sidebarWidth - 3, thumbTop, sidebarWidth - 1, thumbTop + thumb, EditorColors.PANEL_HOVER);
        }
    }

    private static final int ROW_ICON = 11;
    private static final int KIND_ICON_LEFT = 3;

    private static void renderKindIcon(Painter painter, ComponentKind kind, int y, int rowHeight) {
        if (!Icons.has(kind.id())) return;
        int top = y + (rowHeight - Icons.SIZE) / 2;
        Icons.draw(painter, kind.id(), KIND_ICON_LEFT, top, EditorColors.PANEL_TEXT_DIM);
        if (!kind.logisimName().endsWith("Parity")) return;
        painter.pushTransform(KIND_ICON_LEFT + 6.5f, top + Icons.SIZE / 2f, 0.5f);
        painter.text(kind.symbol(), -painter.textWidth(kind.symbol()) / 2, -painter.lineHeight() / 2 + 1, EditorColors.PANEL_TEXT_DIM);
        painter.popTransform();
    }

    private int moduleIconLeft(int slot) {
        return sidebarWidth - 4 - (slot + 1) * ROW_ICON;
    }

    private void renderModuleRow(Painter painter, String name, String label, int y, int rowHeight, boolean hovered, int mouseX) {
        boolean current = name.equals(module);
        boolean placing = name.equals(placingModule);
        boolean placeable = project.canPlace(module, name);
        if (current || placing) painter.fill(0, y, sidebarWidth - 1, y + rowHeight, current ? EditorColors.PANEL_LIGHT : EditorColors.PANEL_ACTIVE);
        else if (hovered) painter.fill(0, y, sidebarWidth - 1, y + rowHeight, EditorColors.PANEL_HOVER);
        int textY = y + (rowHeight - painter.lineHeight()) / 2 + 1;
        int color = current ? EditorColors.PANEL_ACCENT : placeable ? EditorColors.PANEL_TEXT : EditorColors.PANEL_TEXT_DIM;
        boolean main = name.equals(ProjectModel.MAIN);
        int icons = hovered ? (main ? 1 : 3) : 0;
        painter.text(TextFitting.shortened(painter, label, sidebarWidth - 24 - icons * ROW_ICON), 18, textY, color);
        if (pendingConfirm != null && pendingConfirm.equals("module-delete:" + name) && now <= pendingConfirmUntil) {
            painter.fill(moduleIconLeft(0) - 1, y, sidebarWidth - 1, y + rowHeight, EditorColors.PANEL_ERROR);
        }
        if (!hovered) return;
        String[] actions = main ? new String[]{"enter"} : new String[]{"delete", "rename", "enter"};
        for (int slot = 0; slot < actions.length; slot++) {
            int left = moduleIconLeft(slot);
            boolean overIcon = mouseX >= left && mouseX < left + ROW_ICON;
            if (overIcon) painter.fill(left, y, left + ROW_ICON, y + rowHeight, EditorColors.PANEL_ACTIVE);
            Icons.draw(painter, actions[slot], left + 1, y + (rowHeight - Icons.SIZE) / 2, EditorColors.PANEL_TEXT);
        }
    }

    private void renderPortRow(Painter painter, PortEntry port, int y, int rowHeight) {
        LocationReading reading = reading(port.location());
        boolean powered = reading.kind() == LocationReading.Kind.VALUE && reading.value().isFullyDefined() && reading.value().toInt() != 0;
        painter.blockTexture(IoBlockTextures.forVariable(port.input(), powered), 3, y + (rowHeight - IO_TEXTURE_SIZE) / 2, IO_TEXTURE_SIZE);
        String value = readingForPanel(reading, port.width());
        int valueWidth = painter.textWidth(value);
        int textY = y + (rowHeight - painter.lineHeight()) / 2 + 1;
        int nameColor = port.labelled() && !port.duplicated() ? EditorColors.PANEL_TEXT : EditorColors.PANEL_WARNING;
        String name = TextFitting.shortened(painter, port.name(), sidebarWidth - 30 - valueWidth - 6);
        painter.text(name, 22, textY - 4, nameColor);
        String detail = host.translate(port.input() ? "logicraft.editor.ports.input" : "logicraft.editor.ports.output", port.width());
        painter.text(TextFitting.shortened(painter, detail, sidebarWidth - 26), 22, textY + 5, EditorColors.PANEL_TEXT_DIM);
        int valueColor = reading.kind() == LocationReading.Kind.VALUE && reading.value().width() == 1 ? EditorColors.of(reading.value()) : EditorColors.PANEL_TEXT;
        if (valueColor == EditorColors.VALUE_FALSE) valueColor = 0xFF4CAF50;
        painter.text(value, sidebarWidth - valueWidth - 5, textY - 4, valueColor);
    }

    private static String readingForPanel(LocationReading reading, int width) {
        if (reading.kind() != LocationReading.Kind.VALUE) return "-";
        LogicValue value = reading.value();
        if (!value.isFullyDefined()) return value.errorBits() != 0 ? "E" : "x";
        if (width == 1) return value.toInt() == 1 ? "1" : "0";
        return String.valueOf(value.toInt() & LogicValue.maskForWidth(width));
    }

    private void renderAttributeRow(Painter painter, AttributeSpec spec, int y, int rowHeight, boolean hovered) {
        if (hovered) painter.fill(0, y, sidebarWidth - 1, y + rowHeight, EditorColors.PANEL_HOVER);
        int textY = y + (rowHeight - painter.lineHeight()) / 2 + 1;
        String name = host.translate("logicraft.attribute." + spec.name());
        int valueLeft = attributeValueLeft;
        painter.text(TextFitting.shortened(painter, name, valueLeft - 6 - 5), 6, textY, EditorColors.PANEL_TEXT_DIM);
        if (textTarget == spec && textInput != null) {
            textInput.draw(painter, valueLeft - 2, y, sidebarWidth - valueLeft - 1, rowHeight, EditorColors.PANEL_TEXT);
            return;
        }
        String value = attributeDisplay(spec, sharedAttributeValue(spec));
        painter.text(TextFitting.shortened(painter, value, sidebarWidth - valueLeft - 6), valueLeft, textY, EditorColors.PANEL_TEXT);
    }

    private String sharedAttributeValue(AttributeSpec spec) {
        String shared = null;
        for (CircComponent component : selectedComponents) {
            ComponentKind kind = ComponentPalette.editedKindOf(component);
            String value = component.attributes().get(spec.name());
            if (value == null && kind != null) value = kind.defaultAttributes().getOrDefault(spec.name(), defaultShown(spec));
            if (value == null) value = "";
            if (shared == null) shared = value;
            else if (!shared.equals(value)) return "…";
        }
        return shared == null ? "" : shared;
    }

    private static String defaultShown(AttributeSpec spec) {
        if (spec.name().equals("facing")) return "east";
        return spec instanceof AttributeSpec.Toggle ? "false" : "";
    }

    private String attributeDisplay(AttributeSpec spec, String value) {
        if (value.equals("…")) return value;
        if (spec instanceof AttributeSpec.Choice || spec instanceof AttributeSpec.Toggle) {
            String key = "logicraft.value." + spec.name() + "." + value.toLowerCase(Locale.ROOT);
            String translated = host.translate(key);
            return translated.equals(key) ? value : translated;
        }
        if (spec.name().equals("label") && value.isEmpty()) return "—";
        return value;
    }

    private void renderWrapped(Painter painter, String text, int x, int y, int maxWidth, int color) {
        int lineY = y;
        for (String line : GuidePanel.wrap(painter, text, maxWidth)) {
            painter.text(line, x, lineY, color);
            lineY += painter.lineHeight();
        }
    }

    private int[] dialogBounds() {
        int dialogWidth = Math.min(240, width - 40);
        int dialogHeight = Math.min(180, height - 40);
        int x = (width - dialogWidth) / 2;
        int y = (height - dialogHeight) / 2;
        return new int[]{x, y, x + dialogWidth, y + dialogHeight};
    }

    private void renderOpenDialog(Painter painter, int mouseX, int mouseY) {
        painter.fill(0, 0, width, height, 0x90000000);
        int[] box = dialogBounds();
        painter.fill(box[0], box[1], box[2], box[3], EditorColors.PANEL);
        painter.fill(box[0], box[1], box[2], box[1] + 14, EditorColors.PANEL_LIGHT);
        painter.text(host.translate("logicraft.editor.open.title"), box[0] + 5, box[1] + 3, EditorColors.PANEL_ACCENT);
        int listTop = box[1] + 16;
        int listBottom = box[3] - 24;
        painter.pushClip(box[0], listTop, box[2], listBottom);
        if (openDialogFiles.isEmpty()) {
            renderWrapped(painter, host.translate("logicraft.editor.open.empty"), box[0] + 6, listTop + 4, box[2] - box[0] - 12, EditorColors.PANEL_TEXT_DIM);
        }
        int y = listTop - openDialogScroll;
        for (String file : openDialogFiles) {
            boolean hovered = mouseX >= box[0] && mouseX < box[2] && mouseY >= Math.max(y, listTop) && mouseY < Math.min(y + 12, listBottom);
            if (hovered) painter.fill(box[0], y, box[2], y + 12, EditorColors.PANEL_HOVER);
            painter.text(TextFitting.shortened(painter, file, box[2] - box[0] - 12), box[0] + 6, y + 2, EditorColors.PANEL_TEXT);
            y += 12;
        }
        painter.popClip();
        renderWrapped(painter, host.translate("logicraft.editor.open.folder", host.localCircuitFolder()), box[0] + 5, box[3] - 22, box[2] - box[0] - 10, EditorColors.PANEL_TEXT_DIM);
    }

    private void renderTooltip(Painter painter, int mouseX, int mouseY) {
        if (drag != Drag.NONE || openDialogFiles != null || guide.contains(mouseX, mouseY)) return;
        for (Button button : buttons) {
            if (button.contains(mouseX, mouseY)) {
                String key = button.id().equals("fullscreen") && preferences.fullscreen() ? "windowed" : button.id();
                String name = host.translate("logicraft.editor.button." + key);
                tooltip(painter, button.id().equals("world") ? List.of(name, simulationStatusText()) : List.of(name), mouseX, mouseY);
                return;
            }
        }
        if (mouseX < sidebarWidth && mouseY >= canvasTop() && mouseY < canvasBottom()) {
            Row row = rowAt(mouseY);
            if (row == null) return;
            if (row.type() == RowType.MODULE) {
                List<String> lines = moduleTooltip((String) row.target(), mouseX);
                if (!lines.isEmpty()) tooltip(painter, lines, mouseX, mouseY);
            } else if (row.type() == RowType.PORT) {
                PortEntry port = (PortEntry) row.target();
                List<String> problems = new ArrayList<>();
                if (!port.labelled()) problems.add(host.translate("logicraft.editor.ports.unlabelled"));
                if (port.duplicated()) problems.add(host.translate("logicraft.editor.ports.duplicate"));
                if (!problems.isEmpty()) tooltip(painter, problems, mouseX, mouseY);
            }
            return;
        }
        boolean overCanvas = mouseX >= canvasLeft() && mouseX < canvasRight() && mouseY >= canvasTop() && mouseY < canvasBottom();
        if (overCanvas && placingKind == null && placingModule == null) {
            CircComponent underMouse = componentAt(gridX(mouseX), gridY(mouseY));
            if (underMouse != null && CircuitPainter.shortensName(painter, underMouse, document.boundsOf(underMouse))) {
                tooltip(painter, List.of(underMouse.name()), mouseX, mouseY);
            }
        }
    }

    private void tooltip(Painter painter, List<String> lines, int mouseX, int mouseY) {
        int maximumWidth = Math.max(120, Math.min(240, screenWidth / 2));
        List<String> wrapped = new ArrayList<>();
        for (String line : lines) wrapped.addAll(GuidePanel.wrap(painter, line, maximumWidth));
        // Minecraft draws tooltips 12 pixels above the mouse and never moves them down, so over the toolbar they open below it.
        int anchorY = mouseY < TOOLBAR_HEIGHT ? TOOLBAR_HEIGHT + 17 : mouseY;
        painter.tooltip(wrapped, mouseX, anchorY);
    }

    private List<String> moduleTooltip(String name, int mouseX) {
        boolean main = name.equals(ProjectModel.MAIN);
        String[] actions = main ? new String[]{"enter"} : new String[]{"delete", "rename", "enter"};
        for (int slot = 0; slot < actions.length; slot++) {
            int left = moduleIconLeft(slot);
            if (mouseX >= left && mouseX < left + ROW_ICON) return List.of(host.translate("logicraft.editor.module." + actions[slot]));
        }
        return List.of();
    }

    public boolean mousePressed(double screenX, double screenY, int button, int modifiers, boolean doubleClick) {
        if (settings != null) return settings.mousePressed(screenX, screenY, button, modifiers, doubleClick);
        double x = screenX - frameX;
        double y = screenY - frameY;
        if (x < 0 || y < 0 || x >= width || y >= height) return true;
        return pressedInFrame(x, y, button, modifiers, doubleClick);
    }

    private boolean pressedInFrame(double x, double y, int button, int modifiers, boolean doubleClick) {
        lastMouseX = x;
        lastMouseY = y;
        if (openDialogFiles != null) {
            clickOpenDialog(x, y);
            return true;
        }
        if (textInput != null && !clickIsOnTextInput(x, y)) commitTextInput();
        if (y < TOOLBAR_HEIGHT) {
            clickToolbar(x, y, button);
            return true;
        }
        if (y >= canvasBottom()) return true;
        if (x < sidebarWidth) {
            clickSidebar(x, y, button, modifiers, doubleClick);
            return true;
        }
        if (guide.mousePressed(x, y)) return true;
        pressCanvas(x, y, button, modifiers, doubleClick);
        return true;
    }

    private boolean clickIsOnTextInput(double x, double y) {
        if (textTarget == MODULE_NAME_TARGET) return y < TOOLBAR_HEIGHT;
        return x < sidebarWidth && rowAt(y) != null && rowAt(y).target() == textTarget;
    }

    private void clickToolbar(double x, double y, int mouseButton) {
        for (Button button : buttons) {
            if (!button.contains(x, y)) continue;
            if (!isButtonEnabled(button.id())) return;
            switch (button.id()) {
                case "new" -> createModule();
                case "up" -> leaveModule();
                case "open" -> {
                    openDialogFiles = host.localCircuitFiles();
                    openDialogScroll = 0;
                }
                case "save" -> save();
                case "edit" -> {
                    tool = Tool.EDIT;
                    stopPlacing();
                }
                case "poke" -> {
                    tool = Tool.POKE;
                    stopPlacing();
                }
                case "undo" -> undo();
                case "redo" -> redo();
                case "rotate" -> rotateSelection();
                case "delete" -> deleteSelection();
                case "world" -> toggleSimulationMode();
                case "step" -> stepClock();
                case "play" -> {
                    if (mouseButton == EditorInput.BUTTON_RIGHT) {
                        autoTickIndex = (autoTickIndex + 1) % TEST_TICKS_PER_SECOND.length;
                        showBanner(host.translate("logicraft.editor.status.ticks_per_second", TEST_TICKS_PER_SECOND[autoTickIndex]), EditorColors.PANEL_TEXT);
                    } else {
                        autoTick = !autoTick;
                    }
                    if (autoTick) enterTestMode(false);
                }
                case "minus" -> zoomAtCenter(-1);
                case "plus" -> zoomAtCenter(1);
                case "fit" -> fitToContent();
                case "guide" -> toggleGuide(false);
                case "settings" -> openSettings();
                case "fullscreen" -> toggleFullscreen();
                case "close" -> requestCloseFromButton();
                default -> {
                }
            }
            return;
        }
        Button play = button("play");
        Button minus = button("minus");
        if (!inMain() && x > play.x() + play.size() + 6 && (minus == null || x < minus.x() - 6)) startModuleRename(module);
    }

    private void clickSidebar(double x, double y, int button, int modifiers, boolean doubleClick) {
        Row row = rowAt(y);
        if (row == null) return;
        switch (row.type()) {
            case CATEGORY -> {
                ComponentKind.Category category = (ComponentKind.Category) row.target();
                if (!collapsedCategories.remove(category)) collapsedCategories.add(category);
            }
            case KIND -> {
                ComponentKind kind = (ComponentKind) row.target();
                guide.close();
                if (placingKind == kind) {
                    placingKind = null;
                } else {
                    stopPlacing();
                    placingKind = kind;
                    tool = Tool.EDIT;
                    selectedComponents.clear();
                    selectedWires.clear();
                }
            }
            case ATTRIBUTE -> clickAttribute((AttributeSpec) row.target(), button, EditorInput.hasShift(modifiers));
            case MODULES -> modulesCollapsed = !modulesCollapsed;
            case MODULE -> clickModule((String) row.target(), x, doubleClick);
            case NEW_MODULE -> createModule();
            default -> {
            }
        }
    }

    private void clickAttribute(AttributeSpec spec, int button, boolean typeIt) {
        boolean typed = spec instanceof AttributeSpec.Text || spec instanceof AttributeSpec.HexValue || (spec instanceof AttributeSpec.Number && typeIt);
        if (typed) {
            String current = sharedAttributeValue(spec);
            textInput = new TextInput(current.equals("…") ? "" : current, 64, value -> {
                String normalized = spec.normalize(value);
                if (normalized != null) applyAttribute(spec, normalized);
            });
            textTarget = spec;
            return;
        }
        int direction = button == EditorInput.BUTTON_RIGHT ? -1 : 1;
        applyAttribute(spec, spec.step(sharedAttributeValue(spec), direction));
    }

    private void applyAttribute(AttributeSpec spec, String value) {
        if (selectedComponents.isEmpty() || value == null) return;
        List<CircComponent> targets = List.copyOf(selectedComponents);
        if (spec.name().equals("label") && !value.isBlank() && selectionHasPins()) {
            if (pinCount(targets) > 1) {
                showBanner(host.translate("logicraft.editor.banner.label_shared"), EditorColors.PANEL_WARNING);
                return;
            }
            if (document.pinLabelledElsewhere(value, targets) != null) {
                showBanner(host.translate("logicraft.editor.banner.duplicate_label", value.trim()), EditorColors.PANEL_WARNING);
                return;
            }
        }
        Map<CircComponent, CircComponent> change = document.attributeChange(targets, spec.name(), value);
        if (document.findOverlap(change.values(), change.keySet()) != null) {
            showBanner(host.translate("logicraft.editor.banner.no_room"), EditorColors.PANEL_WARNING);
            return;
        }
        List<CircComponent> updated = document.replaceComponents(change);
        selectedComponents.clear();
        selectedComponents.addAll(updated);
        rememberForKindsOf(updated, spec.name(), value);
        documentChanged();
    }

    private boolean selectionHasPins() {
        return pinCount(selectedComponents) > 0;
    }

    private static int pinCount(java.util.Collection<CircComponent> components) {
        int pins = 0;
        for (CircComponent component : components) {
            ComponentKind kind = ComponentPalette.kindOf(component);
            if (kind != null && kind.isPin()) pins++;
        }
        return pins;
    }

    private void rememberForKindsOf(java.util.Collection<CircComponent> components, String attribute, String value) {
        boolean changed = false;
        for (CircComponent component : components) {
            ComponentKind kind = ComponentPalette.editedKindOf(component);
            if (kind != null) changed |= preferences.remember(kind, attribute, value);
        }
        if (changed) host.preferencesChanged(preferences);
    }

    private void rememberForPlacing(String attribute, String value) {
        if (placingKind != null && preferences.remember(placingKind, attribute, value)) host.preferencesChanged(preferences);
    }

    private Row rowAt(double y) {
        int rowTop = canvasTop() - sidebarScroll;
        for (Row row : rows) {
            if (y >= rowTop && y < rowTop + row.height()) return row;
            rowTop += row.height();
        }
        return null;
    }

    private void clickOpenDialog(double x, double y) {
        int[] box = dialogBounds();
        if (x < box[0] || x >= box[2] || y < box[1] || y >= box[3]) {
            openDialogFiles = null;
            return;
        }
        int listTop = box[1] + 16;
        int listBottom = box[3] - 24;
        if (y < listTop || y >= listBottom) return;
        int index = (int) ((y - listTop + openDialogScroll) / 12);
        if (index < 0 || index >= openDialogFiles.size()) return;
        String chosen = openDialogFiles.get(index);
        openDialogFiles = null;
        importLocalFile(chosen);
    }

    private void importLocalFile(String chosen) {
        try {
            String stem = chosen.toLowerCase(Locale.ROOT).endsWith(".circ") ? chosen.substring(0, chosen.length() - 5) : chosen;
            List<String> added = project.importFiles(stem, CircuitFileImport.withLibraries(chosen, host::readLocalCircuit));
            if (added.isEmpty()) return;
            documentChanged();
            enterModule(added.get(0));
        } catch (IOException | CircFormatException unreadable) {
            showBanner(host.translate("logicraft.editor.banner.unreadable", unreadable.getMessage()), EditorColors.PANEL_ERROR);
        }
    }

    private void pressCanvas(double x, double y, int button, int modifiers, boolean doubleClick) {
        dragButton = button;
        dragStartX = x;
        dragStartY = y;
        dragMoved = false;
        double gridX = gridX(x);
        double gridY = gridY(y);
        GridPoint snapped = Viewport.snap(gridX, gridY);

        if (button == EditorInput.BUTTON_RIGHT || button == EditorInput.BUTTON_MIDDLE) {
            drag = Drag.PAN;
            return;
        }
        if (isPlacing()) {
            drag = Drag.NONE;
            GridPoint location = placingLocation(gridX, gridY);
            CircComponent candidate = placingCandidate(location);
            if (document.findOverlap(List.of(candidate), List.of()) != null) {
                showBanner(host.translate("logicraft.editor.banner.no_room"), EditorColors.PANEL_WARNING);
                return;
            }
            if (placingModule != null && !project.canPlace(module, placingModule)) {
                showBanner(host.translate("logicraft.editor.module.loop", placingModule, moduleLabel(module)), EditorColors.PANEL_WARNING);
                stopPlacing();
                return;
            }
            CircComponent placed = placingKind != null ? document.addComponent(placingKind, location, placingOverrides()) : document.add(candidate);
            documentChanged();
            if (!EditorInput.hasCommand(modifiers)) {
                stopPlacing();
                selectedComponents.clear();
                selectedWires.clear();
                selectedComponents.add(placed);
            }
            return;
        }
        if (tool == Tool.POKE) {
            if (!poke(gridX, gridY)) drag = Drag.PAN;
            return;
        }
        CircComponent hitComponent = componentAt(gridX, gridY);
        GridPoint connection = connectionPointNear(gridX, gridY, hitComponent == null ? pickRadius() : Math.min(pickRadius(), 6));
        if (connection != null) {
            startWire(connection);
            return;
        }
        if (hitComponent != null) {
            boolean placedModule = hitComponent.isLocalSubcircuit() && project.has(hitComponent.name());
            if (placedModule && (EditorInput.hasShift(modifiers) || doubleClick)) {
                enterModule(hitComponent.name());
                return;
            }
            if (doubleClick && ComponentPalette.kindOf(hitComponent) != null) {
                ComponentKind kind = ComponentPalette.kindOf(hitComponent);
                selectedComponents.clear();
                selectedWires.clear();
                selectedComponents.add(hitComponent);
                kind.attribute("label").or(() -> kind.attribute("text")).ifPresent(spec -> clickAttribute(spec, EditorInput.BUTTON_LEFT, false));
                return;
            }
            if (EditorInput.hasShift(modifiers)) {
                if (!selectedComponents.remove(hitComponent)) selectedComponents.add(hitComponent);
            } else if (!selectedComponents.contains(hitComponent)) {
                selectedComponents.clear();
                selectedWires.clear();
                selectedComponents.add(hitComponent);
            }
            drag = Drag.MOVE;
            dragGridStart = snapped;
            return;
        }
        CircWire hitWire = wireAt(gridX, gridY);
        if (hitWire != null) {
            wireWasSelectedOnPress = selectedWires.contains(hitWire);
            if (EditorInput.hasShift(modifiers)) {
                if (!selectedWires.remove(hitWire)) selectedWires.add(hitWire);
                drag = Drag.NONE;
                return;
            }
            if (!wireWasSelectedOnPress) {
                selectedComponents.clear();
                selectedWires.clear();
                selectedWires.add(hitWire);
                startWire(WireGeometry.closestGridPoint(hitWire, gridX, gridY, Viewport.GRID));
                return;
            }
            drag = Drag.MOVE;
            dragGridStart = snapped;
            return;
        }
        if (!EditorInput.hasShift(modifiers)) {
            selectedComponents.clear();
            selectedWires.clear();
        }
        drag = Drag.RUBBER_BAND;
    }

    private void startWire(GridPoint from) {
        drag = Drag.WIRE;
        wireStart = from;
        wireHorizontalFirst = null;
    }

    public boolean mouseDragged(double screenX, double screenY, int button, int modifiers) {
        if (settings != null) return settings.mouseDragged(screenX, screenY, button, modifiers);
        double x = screenX - frameX;
        double y = screenY - frameY;
        double previousX = lastMouseX;
        double previousY = lastMouseY;
        lastMouseX = x;
        lastMouseY = y;
        if (Math.abs(x - dragStartX) > 2 || Math.abs(y - dragStartY) > 2) dragMoved = true;
        switch (drag) {
            case PAN -> viewport.panBy(x - previousX, y - previousY);
            case WIRE -> {
                GridPoint current = gridPointAt(x, y);
                GridPoint start = document.wireStartTowards(wireStart, current);
                int deltaX = Math.abs(current.x() - start.x());
                int deltaY = Math.abs(current.y() - start.y());
                if (deltaX == 0 && deltaY == 0) wireHorizontalFirst = null;
                else if (wireHorizontalFirst == null) wireHorizontalFirst = deltaX >= deltaY;
            }
            default -> {
            }
        }
        return true;
    }

    public boolean mouseReleased(double screenX, double screenY, int button, int modifiers) {
        if (settings != null) {
            drag = Drag.NONE;
            return settings.mouseReleased(screenX, screenY, button, modifiers);
        }
        double x = screenX - frameX;
        double y = screenY - frameY;
        Drag finished = drag;
        drag = Drag.NONE;
        switch (finished) {
            case PAN -> {
                if (!dragMoved && button == EditorInput.BUTTON_RIGHT) {
                    if (isPlacing()) stopPlacing();
                    else {
                        selectedComponents.clear();
                        selectedWires.clear();
                    }
                }
            }
            case WIRE -> {
                CircuitDocument.WireEdit edit = wireEdit(x, y);
                if (edit.changesAnything()) {
                    document.applyWireEdit(edit);
                    selectedWires.clear();
                    selectedComponents.clear();
                    documentChanged();
                }
                wireStart = null;
            }
            case MOVE -> {
                GridPoint delta = moveDelta(x, y);
                if (dragMoved && (delta.x() != 0 || delta.y() != 0)) {
                    CircuitDocument.MovePlan plan = document.planMove(List.copyOf(selectedComponents), List.copyOf(selectedWires), delta.x(), delta.y());
                    if (plan.blocked()) {
                        showBanner(host.translate("logicraft.editor.banner.no_room"), EditorColors.PANEL_WARNING);
                        return true;
                    }
                    if (plan.unrouted() > 0) showBanner(host.translate("logicraft.editor.banner.unrouted", plan.unrouted()), EditorColors.PANEL_WARNING);
                    CircuitDocument.Moved moved = document.move(List.copyOf(selectedComponents), List.copyOf(selectedWires), delta.x(), delta.y());
                    selectedComponents.clear();
                    selectedComponents.addAll(moved.components());
                    selectedWires.clear();
                    selectedWires.addAll(moved.wires());
                    documentChanged();
                } else if (!dragMoved && wireWasSelectedOnPress) {
                    wireWasSelectedOnPress = false;
                }
            }
            case RUBBER_BAND -> {
                Box area = Box.spanning((int) Math.floor(gridX(dragStartX)), (int) Math.floor(gridY(dragStartY)),
                        (int) Math.ceil(gridX(x)), (int) Math.ceil(gridY(y)));
                for (CircComponent component : document.components()) if (area.containsBox(document.boundsOf(component))) selectedComponents.add(component);
                for (CircWire wire : document.wires()) if (area.containsBox(WireGeometry.bounds(wire))) selectedWires.add(wire);
            }
            default -> {
            }
        }
        return true;
    }

    public boolean mouseScrolled(double screenX, double screenY, double amount, int modifiers) {
        if (settings != null) return settings.mouseScrolled(screenX, screenY, amount, modifiers);
        double x = screenX - frameX;
        double y = screenY - frameY;
        if (x < 0 || y < 0 || x >= width || y >= height) return true;
        if (openDialogFiles != null) {
            openDialogScroll = Math.max(0, openDialogScroll - (int) Math.signum(amount) * 12);
            return true;
        }
        if (guide.contains(x, y)) {
            guide.mouseScrolled(x, amount);
            return true;
        }
        if (x < sidebarWidth && y >= canvasTop()) {
            Row row = rowAt(y);
            if (row != null && row.type() == RowType.ATTRIBUTE && row.target() instanceof AttributeSpec.Number spec) {
                applyAttribute(spec, spec.step(sharedAttributeValue(spec), amount > 0 ? 1 : -1));
                return true;
            }
            sidebarScroll = Math.max(0, sidebarScroll - (int) Math.signum(amount) * 22);
            return true;
        }
        if (insideCanvas(x, y)) viewport.zoomAround(amount > 0 ? 1 : -1, x, y, canvasLeft(), canvasTop());
        return true;
    }

    public boolean keyPressed(int keycode, int modifiers) {
        if (settings != null) {
            settings.keyPressed(keycode, modifiers);
            return true;
        }
        if (textInput != null) {
            if (textInput.keyPressed(keycode)) {
                textInput = null;
                textTarget = null;
            }
            return true;
        }
        boolean command = EditorInput.hasCommand(modifiers);
        if (keycode == EditorInput.KEY_ESCAPE) return escape();
        if (openDialogFiles != null) return true;
        if (command) {
            if (EditorInput.isLetter(keycode, 'z')) {
                if (EditorInput.hasShift(modifiers)) redo();
                else undo();
            } else if (EditorInput.isLetter(keycode, 'y')) redo();
            else if (EditorInput.isLetter(keycode, 's')) save();
            else if (EditorInput.isLetter(keycode, 'a')) {
                selectedComponents.addAll(document.components());
                selectedWires.addAll(document.wires());
            } else if (EditorInput.isLetter(keycode, 'c')) copySelection();
            else if (EditorInput.isLetter(keycode, 'x')) {
                copySelection();
                deleteSelection();
            } else if (EditorInput.isLetter(keycode, 'v')) paste();
            else if (EditorInput.isLetter(keycode, 'd')) {
                copySelection();
                paste();
            } else if (EditorInput.isLetter(keycode, 't')) stepClock();
            else if (EditorInput.isLetter(keycode, 'k')) {
                autoTick = !autoTick;
                if (autoTick) enterTestMode(false);
            } else if (keycode == '1') tool = Tool.EDIT;
            else if (keycode == '2') tool = Tool.POKE;
            else return false;
            return true;
        }
        switch (keycode) {
            case EditorInput.KEY_DELETE, EditorInput.KEY_BACKSPACE -> deleteSelection();
            case EditorInput.KEY_TAB -> {
                tool = tool == Tool.EDIT ? Tool.POKE : Tool.EDIT;
                stopPlacing();
            }
            case EditorInput.KEY_LEFT, EditorInput.KEY_RIGHT, EditorInput.KEY_UP, EditorInput.KEY_DOWN -> arrow(keycode);
            case '+', '=', EditorInput.KEY_PAD_PLUS -> zoomAtCenter(1);
            case '-', EditorInput.KEY_PAD_MINUS -> zoomAtCenter(-1);
            default -> {
                if (EditorInput.isLetter(keycode, 'r')) rotateSelection();
                else if (EditorInput.isLetter(keycode, 'f')) fitToContent();
                else if (EditorInput.isLetter(keycode, 'w')) toggleSimulationMode();
                else if (EditorInput.isLetter(keycode, 'h')) toggleGuide(true);
                else return false;
            }
        }
        return true;
    }

    public boolean charTyped(int codepoint) {
        if (settings != null) return settings.charTyped(codepoint);
        if (textInput == null) return false;
        textInput.charTyped(codepoint);
        return true;
    }

    private boolean escape() {
        if (openDialogFiles != null) {
            openDialogFiles = null;
            return true;
        }
        if (guide.isOpen()) {
            guide.close();
            return true;
        }
        if (drag != Drag.NONE) {
            drag = Drag.NONE;
            wireStart = null;
            return true;
        }
        if (isPlacing()) {
            stopPlacing();
            return true;
        }
        if (!selectedComponents.isEmpty() || !selectedWires.isEmpty()) {
            selectedComponents.clear();
            selectedWires.clear();
            return true;
        }
        if (!inMain()) {
            leaveModule();
            return true;
        }
        return !mayClose();
    }

    @Override
    public boolean mayClose() {
        if (!project.isModified()) return true;
        if ("close".equals(pendingConfirm) && now <= pendingConfirmUntil) return true;
        pendingConfirm = "close";
        pendingConfirmUntil = now + CONFIRM_MILLIS;
        showBanner(host.translate("logicraft.editor.banner.unsaved_close"), EditorColors.PANEL_WARNING);
        return false;
    }

    private void requestCloseFromButton() {
        if (mayClose()) host.close();
    }

    private void arrow(int keycode) {
        String facing = switch (keycode) {
            case EditorInput.KEY_LEFT -> "west";
            case EditorInput.KEY_RIGHT -> "east";
            case EditorInput.KEY_UP -> "north";
            default -> "south";
        };
        if (placingKind != null) {
            if (placingKind.attribute("facing").isPresent()) rememberForPlacing("facing", facing);
            return;
        }
        List<CircComponent> withFacing = new ArrayList<>();
        for (CircComponent component : selectedComponents) {
            ComponentKind kind = ComponentPalette.editedKindOf(component);
            if (kind != null && kind.attribute("facing").isPresent()) withFacing.add(component);
        }
        if (!withFacing.isEmpty()) {
            Map<CircComponent, CircComponent> change = document.attributeChange(withFacing, "facing", facing);
            if (document.findOverlap(change.values(), change.keySet()) != null) {
                showBanner(host.translate("logicraft.editor.banner.no_room"), EditorColors.PANEL_WARNING);
                return;
            }
            List<CircComponent> updated = document.replaceComponents(change);
            selectedComponents.removeAll(withFacing);
            selectedComponents.addAll(updated);
            rememberForKindsOf(updated, "facing", facing);
            documentChanged();
            return;
        }
        int step = 30;
        switch (keycode) {
            case EditorInput.KEY_LEFT -> viewport.panBy(step, 0);
            case EditorInput.KEY_RIGHT -> viewport.panBy(-step, 0);
            case EditorInput.KEY_UP -> viewport.panBy(0, step);
            default -> viewport.panBy(0, -step);
        }
    }

    private void documentChanged() {
        refreshCaches();
        lastEditMillis = now;
        if (simulationMode == SimulationMode.WORLD && project.isModified()) {
            simulationMode = SimulationMode.TEST;
        }
    }

    private void undo() {
        cancelDrag();
        document.undo();
        documentChanged();
    }

    private void redo() {
        cancelDrag();
        document.redo();
        documentChanged();
    }

    private void cancelDrag() {
        drag = Drag.NONE;
        wireStart = null;
    }

    private void deleteSelection() {
        if (selectedComponents.isEmpty() && selectedWires.isEmpty()) return;
        document.delete(List.copyOf(selectedComponents), List.copyOf(selectedWires));
        selectedComponents.clear();
        selectedWires.clear();
        documentChanged();
    }

    private void rotateSelection() {
        if (placingKind != null) {
            if (placingKind.attribute("facing").isEmpty()) return;
            String current = placingOverrides().getOrDefault("facing", placingKind.defaultAttributes().getOrDefault("facing", "east"));
            rememberForPlacing("facing", switch (current) {
                case "east" -> "south";
                case "south" -> "west";
                case "west" -> "north";
                default -> "east";
            });
            return;
        }
        if (selectedComponents.isEmpty()) return;
        Map<CircComponent, CircComponent> change = document.rotationChange(List.copyOf(selectedComponents));
        if (document.findOverlap(change.values(), change.keySet()) != null) {
            showBanner(host.translate("logicraft.editor.banner.no_room"), EditorColors.PANEL_WARNING);
            return;
        }
        List<CircComponent> rotated = document.replaceComponents(change);
        selectedComponents.clear();
        selectedComponents.addAll(rotated);
        if (rotated.size() == 1) {
            String facing = rotated.get(0).attributes().get("facing");
            if (facing != null) rememberForKindsOf(rotated, "facing", facing);
        }
        documentChanged();
    }

    private void copySelection() {
        if (selectedComponents.isEmpty() && selectedWires.isEmpty()) return;
        clipboard = new CircuitDocument.State(List.copyOf(selectedComponents), List.copyOf(selectedWires));
    }

    private void paste() {
        if (clipboard == null) return;
        List<CircComponent> pastable = new ArrayList<>();
        for (CircComponent copied : clipboard.components()) {
            if (!copied.isLocalSubcircuit() || project.canPlace(module, copied.name())) pastable.add(copied);
            else if (project.has(copied.name())) showBanner(host.translate("logicraft.editor.module.loop", copied.name(), moduleLabel(module)), EditorColors.PANEL_WARNING);
        }
        boolean everythingFits = pastable.size() == clipboard.components().size();
        if (pastable.isEmpty() && clipboard.wires().isEmpty()) return;
        GridPoint offset = document.pasteOffset(pastable, clipboard.wires());
        List<CircComponent> pasted = document.paste(pastable, clipboard.wires(), offset.x(), offset.y());
        selectedComponents.clear();
        selectedWires.clear();
        selectedComponents.addAll(pasted);
        for (CircWire wire : clipboard.wires()) {
            CircWire shifted = new CircWire(wire.from().plus(offset), wire.to().plus(offset));
            for (CircWire candidate : document.wires()) if (WireGeometry.covers(shifted, candidate)) selectedWires.add(candidate);
        }
        // The next paste starts from this one, so copies line up; a clipboard that did not fit whole here is kept as it was copied.
        if (everythingFits) clipboard = new CircuitDocument.State(pasted.isEmpty() ? clipboard.components() : pasted, shiftWires(clipboard.wires(), offset.x(), offset.y()));
        documentChanged();
    }

    private static List<CircWire> shiftWires(List<CircWire> wires, int deltaX, int deltaY) {
        List<CircWire> shifted = new ArrayList<>();
        for (CircWire wire : wires) shifted.add(new CircWire(wire.from().plus(new GridPoint(deltaX, deltaY)), wire.to().plus(new GridPoint(deltaX, deltaY))));
        return shifted;
    }

    private void save() {
        save(false);
    }

    private void save(boolean automatic) {
        if (unreadableProjectReason != null) {
            autosaveRefusedRevision = project.version();
            showBanner(host.translate("logicraft.editor.banner.save_failed", host.translate("logicraft.project.error.unreadable", unreadableProjectReason)),
                    EditorColors.PANEL_ERROR);
            return;
        }
        try {
            Map<String, String> files = project.toFiles();
            savingRevision = project.version();
            savingSinceMillis = now;
            savingAutomatically = automatic;
            host.saveProject(files);
        } catch (CircFormatException | RuntimeException failure) {
            savingRevision = -1;
            autosaveRefusedRevision = project.version();
            showBanner(host.translate("logicraft.editor.banner.save_failed", failure.getMessage()), EditorColors.PANEL_ERROR);
        }
    }

    private void autosaveIfDue() {
        if (savingRevision >= 0 && now - savingSinceMillis > SAVE_TIMEOUT_MILLIS) {
            savingRevision = -1;
            savingAutomatically = false;
        }
        if (unreadableProjectReason != null || !preferences.autosave() || !project.isModified() || savingRevision >= 0) return;
        if (drag != Drag.NONE || textInput != null || project.version() == autosaveRefusedRevision) return;
        if (now - lastEditMillis < AUTOSAVE_DELAY_MILLIS) return;
        save(true);
    }

    private void stepClock() {
        enterTestMode(false);
        localSimulation.tick();
    }

    private boolean poke(double gridX, double gridY) {
        for (CircComponent component : document.components()) {
            ComponentKind kind = ComponentPalette.kindOf(component);
            if (kind == null) continue;
            Box bounds = document.boundsOf(component);
            if (!bounds.contains((int) Math.round(gridX), (int) Math.round(gridY), 1)) continue;
            if (kind == ComponentPalette.INPUT_PIN) {
                enterTestMode(showsWorld());
                PinDescriptor pin = localSimulation.pinAt(component.location());
                if (pin == null) return true;
                LogicValue current = localSimulation.readPin(pin);
                int bit = bitUnderPoint(bounds, pin.width(), gridX, gridY);
                LogicValue[] bits = current.width() == pin.width() ? current.bits() : LogicValue.unknown(pin.width()).bits();
                bits[bit] = bits[bit] == LogicValue.TRUE ? LogicValue.FALSE : LogicValue.TRUE;
                localSimulation.setInput(pin, LogicValue.fromBits(bits));
                return true;
            }
            if (kind.shape() == ComponentKind.Shape.CLOCK) {
                stepClock();
                return true;
            }
        }
        return false;
    }

    private static int bitUnderPoint(Box bounds, int pinWidth, double gridX, double gridY) {
        int rows = (pinWidth + 7) / 8;
        int columns = Math.min(pinWidth, 8);
        int column = (int) Math.max(0, Math.min(columns - 1, (gridX - bounds.x()) / Math.max(1, bounds.width() / (double) columns)));
        int row = (int) Math.max(0, Math.min(rows - 1, (gridY - bounds.y()) / Math.max(1, bounds.height() / (double) rows)));
        int fromMostSignificant = row * 8 + column;
        if (rows > 1 && row == rows - 1) fromMostSignificant -= 8 - (pinWidth - (rows - 1) * 8);
        return Math.max(0, Math.min(pinWidth - 1, pinWidth - 1 - fromMostSignificant));
    }

    private boolean insideCanvas(double x, double y) {
        return x >= canvasLeft() && x < canvasRight() && y >= canvasTop() && y < canvasBottom();
    }

    private double gridX(double screenX) {
        return viewport.toGridX(screenX, canvasLeft());
    }

    private double gridY(double screenY) {
        return viewport.toGridY(screenY, canvasTop());
    }

    /** The part of the circuit on screen, widened so that labels beside a component that is just off screen still show. */
    private Box visibleGridArea() {
        int left = (int) Math.floor(gridX(canvasLeft())) - LABEL_REACH;
        int top = (int) Math.floor(gridY(canvasTop())) - LABEL_REACH;
        int right = (int) Math.ceil(gridX(canvasRight())) + LABEL_REACH;
        int bottom = (int) Math.ceil(gridY(canvasBottom())) + LABEL_REACH;
        return new Box(left, top, right - left, bottom - top);
    }

    private static final int LABEL_REACH = 200;

    private GridPoint gridPointAt(double screenX, double screenY) {
        return Viewport.snap(gridX(screenX), gridY(screenY));
    }

    private GridPoint moveDelta(double screenX, double screenY) {
        GridPoint now = gridPointAt(screenX, screenY);
        return new GridPoint(now.x() - dragGridStart.x(), now.y() - dragGridStart.y());
    }

    private CircuitDocument.WireEdit wireEdit(double screenX, double screenY) {
        GridPoint end = gridPointAt(screenX, screenY);
        return document.wireEdit(document.wireStartTowards(wireStart, end), end, wireHorizontalFirst == null || wireHorizontalFirst);
    }

    /** The path of a wire being drawn, carried on to the tip of each gate whose output it takes, as the gate will draw it. */
    private List<GridPoint> reachingOutputTips(List<GridPoint> path) {
        TwoPointOutput startsOn = document.twoPointOutputAt(path.get(0));
        TwoPointOutput endsOn = document.twoPointOutputAt(path.get(path.size() - 1));
        if (startsOn == null && endsOn == null) return path;
        List<GridPoint> reaching = new ArrayList<>(path.size() + 2);
        if (startsOn != null) reaching.add(startsOn.tip());
        reaching.addAll(path);
        if (endsOn != null) reaching.add(endsOn.tip());
        return reaching;
    }

    private double pickRadius() {
        return Math.max(4, 5 / viewport.zoom());
    }

    private GridPoint connectionPointNear(double gridX, double gridY, double radius) {
        GridPoint best = null;
        double bestDistance = radius;
        for (GridPoint port : document.allPorts()) {
            double distance = Math.hypot(port.x() - gridX, port.y() - gridY);
            if (distance <= bestDistance) {
                best = port;
                bestDistance = distance;
            }
        }
        for (GridPoint end : cachedEndpointUse.keySet()) {
            double distance = Math.hypot(end.x() - gridX, end.y() - gridY);
            if (distance <= bestDistance) {
                best = end;
                bestDistance = distance;
            }
        }
        return best != null ? best : document.outputPointByTipNear(gridX, gridY, radius);
    }

    private CircComponent componentAt(double gridX, double gridY) {
        List<CircComponent> components = document.components();
        for (int index = components.size() - 1; index >= 0; index--) {
            CircComponent component = components.get(index);
            if (document.boundsOf(component).contains((int) Math.round(gridX), (int) Math.round(gridY), 1)) return component;
        }
        return null;
    }

    private CircWire wireAt(double gridX, double gridY) {
        double radius = pickRadius();
        CircWire best = null;
        double bestDistance = radius;
        for (CircWire wire : document.wires()) {
            double distance = WireGeometry.distance(wire, gridX, gridY);
            if (distance <= bestDistance) {
                best = wire;
                bestDistance = distance;
            }
        }
        return best;
    }

    private Map<String, String> placingOverrides() {
        if (placingKind == null) return Map.of();
        Map<String, String> remembered = new LinkedHashMap<>(preferences.attributesFor(placingKind));
        if (!MinimalVariant.isChosen(remembered)) remembered.remove(MinimalVariant.ATTRIBUTE);
        return remembered;
    }

    private boolean isPlacing() {
        return placingKind != null || placingModule != null;
    }

    private void stopPlacing() {
        placingKind = null;
        placingModule = null;
    }

    private CircComponent placingCandidate(GridPoint at) {
        if (placingKind != null) return placingKind.create(at, placingOverrides());
        CircComponent instance = ProjectModel.instanceOf(placingModule, at);
        for (Map.Entry<String, String> attribute : preferences.attributesFor(ComponentPalette.MODULE).entrySet()) {
            boolean logisimLayout = attribute.getKey().equals("size") && SubcircuitPortLayout.compactLength(attribute.getValue()) == 0;
            if (!logisimLayout) instance = CircuitDocument.withAttribute(instance, attribute.getKey(), attribute.getValue());
        }
        return instance;
    }

    /** Where the placed component goes so that the mouse holds it by its middle rather than by its anchor. */
    private GridPoint placingLocation(double gridX, double gridY) {
        Box offsets = ComponentGeometry.bounds(placingCandidate(GridPoint.ORIGIN), document.project());
        return Viewport.snap(gridX - (offsets.x() + offsets.width() / 2.0), gridY - (offsets.y() + offsets.height() / 2.0));
    }

    private void clickModule(String name, double x, boolean doubleClick) {
        boolean main = name.equals(ProjectModel.MAIN);
        String[] actions = main ? new String[]{"enter"} : new String[]{"delete", "rename", "enter"};
        for (int slot = 0; slot < actions.length; slot++) {
            int left = moduleIconLeft(slot);
            if (x < left || x >= left + ROW_ICON) continue;
            switch (actions[slot]) {
                case "delete" -> deleteModule(name);
                case "rename" -> startModuleRename(name);
                default -> enterModule(name);
            }
            return;
        }
        if (doubleClick || main || name.equals(module)) {
            enterModule(name);
            return;
        }
        if (!project.canPlace(module, name)) {
            showBanner(host.translate("logicraft.editor.module.loop", name, moduleLabel(module)), EditorColors.PANEL_WARNING);
            return;
        }
        guide.close();
        boolean already = name.equals(placingModule);
        stopPlacing();
        if (!already) {
            placingModule = name;
            tool = Tool.EDIT;
            selectedComponents.clear();
            selectedWires.clear();
        }
    }

    private void createModule() {
        String created = project.createModule(host.translate("logicraft.editor.module.default_name"));
        documentChanged();
        enterModule(created);
        startModuleRename(created);
    }

    private void startModuleRename(String name) {
        if (name.equals(ProjectModel.MAIN) || !project.has(name)) return;
        textInput = new TextInput(name, io.github.itgourmand.logicraft.engine.project.ProjectFiles.MAXIMUM_NAME_LENGTH, typed -> renameModule(name, typed));
        textTarget = MODULE_NAME_TARGET;
        if (!name.equals(module)) enterModule(name);
    }

    private void renameModule(String name, String typed) {
        if (typed.strip().equals(name)) return;
        String renamed = project.renameModule(name, typed);
        if (renamed == null) {
            showBanner(host.translate("logicraft.editor.module.bad_name", typed.strip()), EditorColors.PANEL_WARNING);
            return;
        }
        if (module.equals(name)) module = renamed;
        List<String> steps = new ArrayList<>(trail);
        trail.clear();
        for (String step : steps) trail.add(step.equals(name) ? renamed : step);
        Viewport kept = viewportsByModule.remove(name);
        if (kept != null) viewportsByModule.put(renamed, kept);
        if (name.equals(placingModule)) placingModule = renamed;
        document = project.document(module);
        cachedRevision = -1;
        documentChanged();
    }

    private void deleteModule(String name) {
        java.util.Set<String> users = project.usersOf(name);
        if (!users.isEmpty()) {
            List<String> labels = new ArrayList<>();
            for (String user : users) labels.add(moduleLabel(user));
            showBanner(host.translate("logicraft.editor.module.in_use", name, String.join(", ", labels)), EditorColors.PANEL_WARNING);
            return;
        }
        String action = "module-delete:" + name;
        if (!action.equals(pendingConfirm) || now > pendingConfirmUntil) {
            pendingConfirm = action;
            pendingConfirmUntil = now + CONFIRM_MILLIS;
            showBanner(host.translate("logicraft.editor.module.confirm_delete", name), EditorColors.PANEL_WARNING);
            return;
        }
        pendingConfirm = null;
        if (name.equals(module)) {
            trail.clear();
            switchTo(ProjectModel.MAIN);
        }
        trail.remove(name);
        if (name.equals(placingModule)) placingModule = null;
        project.deleteModule(name);
        viewportsByModule.remove(name);
        documentChanged();
    }

    public void enterModule(String name) {
        if (!project.has(name) || name.equals(module)) return;
        if (name.equals(ProjectModel.MAIN)) trail.clear();
        else if (trail.contains(name)) {
            while (!trail.isEmpty() && !trail.peek().equals(name)) trail.pop();
            trail.pop();
        } else trail.push(module);
        switchTo(name);
    }

    private void leaveModule() {
        if (inMain()) return;
        switchTo(trail.isEmpty() ? ProjectModel.MAIN : trail.pop());
    }

    private void switchTo(String name) {
        cancelDrag();
        stopPlacing();
        if (textTarget != MODULE_NAME_TARGET) {
            textInput = null;
            textTarget = null;
        }
        selectedComponents.clear();
        selectedWires.clear();
        viewportsByModule.put(module, viewport);
        module = name;
        project.refresh(name);
        document = project.document(name);
        localSimulation = new LiveCircuit();
        cachedRevision = -1;
        cachedMovePlan = null;
        refreshCaches();
        Viewport remembered = viewportsByModule.get(name);
        if (remembered != null) {
            viewport = remembered;
        } else {
            viewport = new Viewport();
            fitToContent();
        }
        if (!inMain()) simulationMode = SimulationMode.TEST;
        else if (!testChosenByUser) simulationMode = SimulationMode.WORLD;
    }

    private void toggleGuide(boolean aboutSelection) {
        if (guide.isOpen()) {
            guide.close();
            return;
        }
        ComponentKind shown = !aboutSelection ? null : placingKind != null ? placingKind : sharedSelectedKind();
        guide.open(shown);
    }

    private void openSettings() {
        commitTextInput();
        stopPlacing();
        settings = new SettingsView(new SettingsHost());
    }

    public SettingsView openedSettings() {
        return settings;
    }

    private final class SettingsHost implements SettingsView.Host {
        @Override
        public String translate(String key, Object... arguments) {
            return host.translate(key, arguments);
        }

        @Override
        public EditorPreferences preferences() {
            return preferences;
        }

        @Override
        public void preferencesChanged(EditorPreferences changed) {
            host.preferencesChanged(changed);
            autosaveRefusedRevision = -1;
            resize(screenWidth, screenHeight);
        }

        @Override
        public void reloadColors() {
            host.reloadColors();
        }

        @Override
        public void saveColors(String colorFileText) {
            host.saveColors(colorFileText);
        }

        @Override
        public void close() {
            settings = null;
        }
    }

    private void zoomAtCenter(int steps) {
        viewport.zoomAround(steps, (canvasLeft() + canvasRight()) / 2.0, (canvasTop() + canvasBottom()) / 2.0, canvasLeft(), canvasTop());
    }

    private void commitTextInput() {
        if (textInput == null) return;
        TextInput finishing = textInput;
        textInput = null;
        finishing.keyPressed(EditorInput.KEY_ENTER);
        textTarget = null;
    }

    private static int parseInt(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException unreadable) {
            return fallback;
        }
    }

    private static String shorten(String text, int maximumCharacters) {
        if (text == null) return "";
        return text.length() <= maximumCharacters ? text : text.substring(0, maximumCharacters - 1) + "…";
    }

    public CircuitDocument document() {
        return document;
    }

    public String projectName() {
        return projectName;
    }

    public Tool tool() {
        return tool;
    }

    public boolean isShowingWorld() {
        return showsWorld();
    }

    public Set<CircComponent> selectedComponents() {
        return Set.copyOf(selectedComponents);
    }

    public Set<CircWire> selectedWires() {
        return Set.copyOf(selectedWires);
    }

    public void choosePlacing(ComponentKind kind) {
        stopPlacing();
        placingKind = kind;
        tool = Tool.EDIT;
    }

    public String currentModule() {
        return module;
    }

    public ProjectModel project() {
        return project;
    }

    public boolean isEditingText() {
        return settings != null ? settings.isEditingText() : textInput != null;
    }

    public int[] textFieldArea() {
        if (settings != null) return settings.textFieldArea();
        if (textInput == null) return new int[]{0, 0, 0, 0};
        int[] area = textInput.lastArea();
        return new int[]{area[0] + frameX, area[1] + frameY, area[2], area[3]};
    }

    public boolean isGuideOpen() {
        return guide.isOpen();
    }

    public static int toolbarHeight() {
        return TOOLBAR_HEIGHT;
    }

    public int sidebarWidth() {
        return sidebarWidth;
    }

    public float screenX(double gridX) {
        return viewport.toScreenX(gridX, canvasLeft()) + frameX;
    }

    public float screenY(double gridY) {
        return viewport.toScreenY(gridY, canvasTop()) + frameY;
    }

    public boolean isFullscreen() {
        return preferences.fullscreen();
    }

    private void toggleFullscreen() {
        preferences.setFullscreen(!preferences.fullscreen());
        host.preferencesChanged(preferences);
        resize(screenWidth, screenHeight);
    }
}
