package io.github.itgourmand.logicraft.project;

import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.block.LogicCoreBlockEntity;
import io.github.itgourmand.logicraft.block.PortBlockEntity;
import io.github.itgourmand.logicraft.component.PortLink;
import io.github.itgourmand.logicraft.engine.circ.CircFileReader;
import io.github.itgourmand.logicraft.engine.circ.CircFormatException;
import io.github.itgourmand.logicraft.engine.editor.transfer.ChunkedTransfer;
import io.github.itgourmand.logicraft.engine.editor.transfer.EditorMessages;
import io.github.itgourmand.logicraft.engine.project.ProjectFiles;
import io.github.itgourmand.logicraft.engine.project.ProjectStore;
import io.github.itgourmand.logicraft.engine.simulation.PinDescriptor;
import io.github.itgourmand.logicraft.engine.text.WholeCharacters;
import io.github.itgourmand.logicraft.network.EditorPayloads;
import io.github.itgourmand.logicraft.platform.Services;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

public final class ProjectSessions {
    private static final int LIVE_INTERVAL_TICKS = 2;
    private static final int LIST_INTERVAL_TICKS = 20;
    private static final double VIEWING_DISTANCE = 4.0;
    private static final int MAXIMUM_OPENED_BYTES = EditorMessages.MAXIMUM_MESSAGE_BYTES - 64 * 1024;
    private static final AtomicInteger TRANSFER_IDS = new AtomicInteger();

    private enum Kind {LIST, EDITOR, PORT}

    private static final class Viewer {
        final Kind kind;
        final ResourceKey<Level> dimension;
        final BlockPos target;
        final UUID projectId;
        byte[] lastSent;

        Viewer(Kind kind, ResourceKey<Level> dimension, BlockPos target, UUID projectId) {
            this.kind = kind;
            this.dimension = dimension;
            this.target = target.immutable();
            this.projectId = projectId;
        }
    }

    private final LogiCraftServer world;
    private final Map<UUID, Viewer> viewers = new HashMap<>();
    private final Map<UUID, ChunkedTransfer.Assembler> uploads = new HashMap<>();

    ProjectSessions(LogiCraftServer world) {
        this.world = world;
    }

    public static void openProjectList(LogicCoreBlockEntity core, ServerPlayer player) {
        if (core.getLevel() instanceof ServerLevel level) LogiCraftServer.of(level.getServer()).sessions().showList(player, core.getBlockPos());
    }

    public static void openPortSetup(PortBlockEntity port, ServerPlayer player) {
        if (port.getLevel() instanceof ServerLevel level) LogiCraftServer.of(level.getServer()).sessions().showPortSetup(player, port);
    }

    public static void receiveAction(EditorPayloads.Action action, ServerPlayer player) {
        if (player.level() instanceof ServerLevel level) LogiCraftServer.of(level.getServer()).sessions().handle(action, player);
    }

    public static void receiveSavePart(EditorPayloads.SavePart payload, ServerPlayer player) {
        if (player.level() instanceof ServerLevel level) LogiCraftServer.of(level.getServer()).sessions().receivePart(payload, player);
    }

    private void showList(ServerPlayer player, BlockPos core) {
        world.store().rescan();
        byte[] sent = sendScreenOrNull(player, core, projectList());
        if (sent == null) return;
        Viewer viewer = new Viewer(Kind.LIST, player.level().dimension(), core, null);
        viewer.lastSent = sent;
        viewers.put(player.getUUID(), viewer);
        uploads.remove(player.getUUID());
    }

    private EditorMessages.ProjectList projectList() {
        List<EditorMessages.ProjectSummary> summaries = new ArrayList<>();
        for (ProjectStore.Project project : world.store().projects()) {
            ProjectRuntime runtime = world.runtime(project.id());
            if (runtime == null) continue;
            summaries.add(new EditorMessages.ProjectSummary(project.id().toString(), project.name(), runtime.moduleCount(), runtime.portCount(), runtime.status()));
        }
        return new EditorMessages.ProjectList(summaries);
    }

    private void showPortSetup(ServerPlayer player, PortBlockEntity port) {
        byte[] sent = sendScreenOrNull(player, port.getBlockPos(), portSetup(port));
        if (sent != null) viewers.put(player.getUUID(), new Viewer(Kind.PORT, player.level().dimension(), port.getBlockPos(), null));
    }

    private EditorMessages.PortSetup portSetup(PortBlockEntity port) {
        List<EditorMessages.ProjectPins> projects = new ArrayList<>();
        for (ProjectStore.Project project : world.store().projects()) {
            ProjectRuntime runtime = world.runtime(project.id());
            if (runtime != null) projects.add(new EditorMessages.ProjectPins(project.id().toString(), project.name(), runtime.pinChoices()));
        }
        PortLink link = port.link().orElse(null);
        return new EditorMessages.PortSetup(link == null ? "" : link.projectId().toString(), link == null ? "" : link.pinName(), projects);
    }

    private void showEditor(ServerPlayer player, BlockPos core, UUID projectId) {
        ProjectStore store = world.store();
        Optional<ProjectStore.Project> project = store.find(projectId);
        if (project.isEmpty()) {
            feedback(player, core, EditorPayloads.Feedback.ERROR, "", "logicraft.project.error.missing", "");
            refreshLists();
            return;
        }
        Map<String, String> modules;
        try {
            modules = store.readModules(projectId);
        } catch (ProjectStore.ProjectException unreadable) {
            feedback(player, core, EditorPayloads.Feedback.ERROR, "", unreadable.messageKey(), unreadable.argument());
            return;
        }
        long size = 0;
        for (String circXml : modules.values()) size += circXml.length();
        if (size > MAXIMUM_OPENED_BYTES) {
            feedback(player, core, EditorPayloads.Feedback.ERROR, "", "logicraft.project.error.too_large", project.get().name());
            return;
        }
        // The editor would show an empty circuit in place of files it cannot read, and saving that would erase them.
        try {
            ProjectFiles.assemble(modules);
        } catch (CircFormatException unreadable) {
            feedback(player, core, EditorPayloads.Feedback.ERROR, "", "logicraft.project.error.unreadable", String.valueOf(unreadable.getMessage()));
            return;
        }
        String hash = ProjectFiles.hash(modules);
        ProjectRuntime runtime = world.runtime(projectId);
        if (runtime == null) return;
        if (!hash.equals(runtime.hash())) runtime = world.reload(projectId);
        EditorMessages.OpenProject opened = new EditorMessages.OpenProject(projectId.toString(), project.get().name(), modules, hash,
                runtime.status(), runtime.failure());
        if (sendScreenOrNull(player, core, opened) == null) return;
        viewers.put(player.getUUID(), new Viewer(Kind.EDITOR, player.level().dimension(), core, projectId));
        uploads.remove(player.getUUID());
    }

    private byte[] sendScreenOrNull(ServerPlayer player, BlockPos target, EditorMessages.Screen screen) {
        byte[] message = EditorMessages.encode(screen);
        if (sendEncoded(player, target, message)) return message;
        String what = screen instanceof EditorMessages.OpenProject opened ? opened.projectName() : "LogiCraft";
        feedback(player, target, EditorPayloads.Feedback.ERROR, "", "logicraft.project.error.too_large", what);
        return null;
    }

    private void handle(EditorPayloads.Action action, ServerPlayer player) {
        UUID playerId = player.getUUID();
        switch (action.action()) {
            case EditorPayloads.Action.SCREEN_CLOSED -> {
                Viewer viewer = viewers.get(playerId);
                if (viewer != null && viewer.target.equals(action.target())) {
                    viewers.remove(playerId);
                    uploads.remove(playerId);
                }
            }
            case EditorPayloads.Action.SHOW_PROJECT_LIST -> {
                if (usableBlockOrNull(player, action.target(), LogicCoreBlockEntity.class, false) != null) {
                    showList(player, action.target());
                } else {
                    viewers.remove(playerId);
                    uploads.remove(playerId);
                    feedback(player, action.target(), EditorPayloads.Feedback.CLOSE_SCREEN, "", "", "");
                }
            }
            case EditorPayloads.Action.CREATE_PROJECT -> {
                if (usableBlockOrNull(player, action.target(), LogicCoreBlockEntity.class, true) == null) return;
                try {
                    ProjectStore.Project created = world.store().create(action.first());
                    LogiCraft.LOG.info("{} created the project {}", player.getName().getString(), created.name());
                    refreshLists();
                } catch (ProjectStore.ProjectException refused) {
                    feedback(player, action.target(), EditorPayloads.Feedback.ERROR, "", refused.messageKey(), refused.argument());
                }
            }
            case EditorPayloads.Action.RENAME_PROJECT -> {
                UUID projectId = projectId(action.first());
                if (projectId == null || usableBlockOrNull(player, action.target(), LogicCoreBlockEntity.class, true) == null) return;
                try {
                    world.store().rename(projectId, action.second());
                    refreshLists();
                } catch (ProjectStore.ProjectException refused) {
                    feedback(player, action.target(), EditorPayloads.Feedback.ERROR, "", refused.messageKey(), refused.argument());
                }
            }
            case EditorPayloads.Action.DELETE_PROJECT -> {
                UUID projectId = projectId(action.first());
                if (projectId == null || usableBlockOrNull(player, action.target(), LogicCoreBlockEntity.class, true) == null) return;
                String name = world.store().find(projectId).map(ProjectStore.Project::name).orElse("");
                try {
                    world.store().delete(projectId);
                    world.forget(projectId);
                    LogiCraft.LOG.info("{} deleted the project {}", player.getName().getString(), name);
                    projectDeleted(projectId);
                    refreshLists();
                } catch (ProjectStore.ProjectException refused) {
                    feedback(player, action.target(), EditorPayloads.Feedback.ERROR, "", refused.messageKey(), refused.argument());
                }
            }
            case EditorPayloads.Action.OPEN_PROJECT -> {
                UUID projectId = projectId(action.first());
                if (projectId != null && usableBlockOrNull(player, action.target(), LogicCoreBlockEntity.class, true) != null) {
                    showEditor(player, action.target(), projectId);
                }
            }
            case EditorPayloads.Action.LINK_PORT -> setPortLink(player, action);
            default -> {
            }
        }
    }

    private static UUID projectId(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    private void projectDeleted(UUID projectId) {
        Iterator<Map.Entry<UUID, Viewer>> entries = viewers.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<UUID, Viewer> entry = entries.next();
            Viewer viewer = entry.getValue();
            if (viewer.kind != Kind.EDITOR || !projectId.equals(viewer.projectId)) continue;
            entries.remove();
            uploads.remove(entry.getKey());
            ServerPlayer player = world.server().getPlayerList().getPlayer(entry.getKey());
            if (player != null) feedback(player, viewer.target, EditorPayloads.Feedback.ERROR, "", "logicraft.project.error.deleted", "");
        }
    }

    private void setPortLink(ServerPlayer player, EditorPayloads.Action action) {
        PortBlockEntity port = usableBlockOrNull(player, action.target(), PortBlockEntity.class, true);
        if (port == null) return;
        if (action.first().isEmpty()) {
            port.setLink(null);
        } else {
            UUID projectId = projectId(action.first());
            Optional<ProjectStore.Project> project = projectId == null ? Optional.empty() : world.store().find(projectId);
            ProjectRuntime runtime = projectId == null ? null : world.runtime(projectId);
            if (project.isEmpty() || runtime == null) {
                feedback(player, action.target(), EditorPayloads.Feedback.ERROR, "", "logicraft.project.error.missing", "");
            } else {
                String pinName = action.second();
                PinDescriptor pin = pinName.isEmpty() ? null : runtime.pin(pinName);
                if (!pinName.isEmpty() && pin == null) {
                    feedback(player, action.target(), EditorPayloads.Feedback.ERROR, "", "logicraft.port_setup.no_such_pin", pinName);
                } else {
                    port.setLink(new PortLink(projectId, project.get().name(), pinName));
                    if (pin != null) port.showConnected(ProjectRuntime.modeOf(pin), 0);
                }
            }
        }
        sendScreenOrNull(player, action.target(), portSetup(port));
    }

    private void receivePart(EditorPayloads.SavePart payload, ServerPlayer player) {
        UUID playerId = player.getUUID();
        if (usableBlockOrNull(player, payload.target(), LogicCoreBlockEntity.class, false) == null) {
            if (uploads.remove(playerId) != null || payload.index() == payload.count() - 1) {
                feedback(player, payload.target(), EditorPayloads.Feedback.SAVE_FAILED, "", "logicraft.editor.core_missing", "");
            }
            return;
        }
        ChunkedTransfer.Assembler assembler = uploads.computeIfAbsent(playerId, ignored -> new ChunkedTransfer.Assembler(EditorMessages.MAXIMUM_COMPRESSED_BYTES));
        byte[] whole = assembler.accept(payload.part());
        if (whole == null) return;
        uploads.remove(playerId);
        try {
            EditorMessages.SaveProject save = EditorMessages.decodeSaveProject(whole);
            UUID projectId = projectId(save.projectId());
            if (projectId == null || world.store().find(projectId).isEmpty()) {
                throw new ProjectStore.ProjectException("logicraft.project.error.missing", "");
            }
            checkSavedFiles(save.modules());
            world.store().writeModules(projectId, save.modules());
            ProjectRuntime runtime = world.reload(projectId);
            for (Viewer viewer : viewers.values()) if (projectId.equals(viewer.projectId)) viewer.lastSent = null;
            feedback(player, payload.target(), EditorPayloads.Feedback.SAVED, runtime == null ? "" : runtime.hash(), "", "");
            LogiCraft.LOG.debug("{} saved the project {}", player.getName().getString(), projectId);
        } catch (IOException corrupted) {
            feedback(player, payload.target(), EditorPayloads.Feedback.SAVE_FAILED, "", "logicraft.editor.save_rejected", String.valueOf(corrupted.getMessage()));
        } catch (ProjectStore.ProjectException refused) {
            feedback(player, payload.target(), EditorPayloads.Feedback.SAVE_FAILED, "", refused.messageKey(), refused.argument());
        } catch (RuntimeException unexpected) {
            LogiCraft.LOG.error("The project sent by {} could not be saved", player.getName().getString(), unexpected);
            feedback(player, payload.target(), EditorPayloads.Feedback.SAVE_FAILED, "", "logicraft.editor.save_rejected", String.valueOf(unexpected.getMessage()));
        }
    }

    // A circuit that does not simulate is still saved, so no work is lost; the project then shows as failed.
    private static void checkSavedFiles(Map<String, String> modules) throws ProjectStore.ProjectException {
        if (!modules.containsKey(ProjectFiles.MAIN)) throw new ProjectStore.ProjectException("logicraft.project.error.missing", ProjectFiles.MAIN);
        for (Map.Entry<String, String> module : modules.entrySet()) {
            if (module.getValue().length() > CircFileReader.MAXIMUM_FILE_LENGTH) {
                throw new ProjectStore.ProjectException("logicraft.project.error.too_large", module.getKey());
            }
        }
        try {
            ProjectFiles.Loaded loaded = ProjectFiles.assemble(modules);
            String loop = ProjectFiles.findLoop(ProjectFiles.dependencies(loaded.project()));
            if (loop != null) throw new ProjectStore.ProjectException("logicraft.project.error.loop", loop);
        } catch (CircFormatException unreadable) {
            throw new ProjectStore.ProjectException("logicraft.editor.save_rejected", String.valueOf(unreadable.getMessage()));
        }
    }

    Set<UUID> watchedProjects() {
        if (viewers.isEmpty()) return Set.of();
        Set<UUID> watched = new HashSet<>();
        for (Viewer viewer : viewers.values()) if (viewer.kind == Kind.EDITOR) watched.add(viewer.projectId);
        return watched;
    }

    void afterStep(long tick) {
        if (viewers.isEmpty() || tick % LIVE_INTERVAL_TICKS != 0) return;
        boolean refreshLists = tick % LIST_INTERVAL_TICKS == 0;
        Map<UUID, byte[]> liveByProject = new HashMap<>();
        byte[] list = null;
        Iterator<Map.Entry<UUID, Viewer>> entries = viewers.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<UUID, Viewer> entry = entries.next();
            Viewer viewer = entry.getValue();
            ServerPlayer player = world.server().getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.isRemoved()) {
                entries.remove();
                uploads.remove(entry.getKey());
                continue;
            }
            if (!viewerMayStillUseBlock(player, viewer)) {
                entries.remove();
                uploads.remove(entry.getKey());
                if (viewer.kind == Kind.EDITOR) feedback(player, viewer.target, EditorPayloads.Feedback.ERROR, "", "logicraft.editor.core_missing", "");
                else feedback(player, viewer.target, EditorPayloads.Feedback.CLOSE_SCREEN, "", "", "");
                continue;
            }
            if (viewer.kind == Kind.EDITOR) {
                byte[] live = liveByProject.computeIfAbsent(viewer.projectId, id -> {
                    ProjectRuntime runtime = world.runtime(id);
                    return runtime == null ? new byte[0] : EditorMessages.encode(runtime.liveSnapshot());
                });
                if (live.length == 0 || live.length > EditorPayloads.MAXIMUM_PART_BYTES || Arrays.equals(live, viewer.lastSent)) continue;
                viewer.lastSent = live;
                Services.PLATFORM.sendToPlayer(player, new EditorPayloads.LiveState(viewer.target, live));
            } else if (viewer.kind == Kind.LIST && (refreshLists || viewer.lastSent == null)) {
                if (list == null) list = EditorMessages.encode(projectList());
                if (Arrays.equals(list, viewer.lastSent)) continue;
                viewer.lastSent = list;
                sendEncoded(player, viewer.target, list);
            }
        }
    }

    private void refreshLists() {
        byte[] list = null;
        for (Map.Entry<UUID, Viewer> entry : viewers.entrySet()) {
            Viewer viewer = entry.getValue();
            if (viewer.kind != Kind.LIST) continue;
            ServerPlayer player = world.server().getPlayerList().getPlayer(entry.getKey());
            if (player == null) continue;
            if (list == null) list = EditorMessages.encode(projectList());
            viewer.lastSent = list;
            sendEncoded(player, viewer.target, list);
        }
    }

    private static boolean sendEncoded(ServerPlayer player, BlockPos target, byte[] message) {
        List<ChunkedTransfer.Part> parts;
        try {
            parts = ChunkedTransfer.split(TRANSFER_IDS.incrementAndGet(), message, ChunkedTransfer.CLIENTBOUND_PART_BYTES);
        } catch (IllegalArgumentException tooLarge) {
            LogiCraft.LOG.warn("A LogiCraft screen is too large to send ({} bytes)", message.length);
            return false;
        }
        for (ChunkedTransfer.Part part : parts) {
            Services.PLATFORM.sendToPlayer(player, new EditorPayloads.OpenPart(target, part.transferId(), part.index(), part.count(), part.bytes()));
        }
        return true;
    }

    private boolean viewerMayStillUseBlock(ServerPlayer player, Viewer viewer) {
        if (!player.level().dimension().equals(viewer.dimension) || !(player.level() instanceof ServerLevel level) || !level.isLoaded(viewer.target)) return false;
        BlockEntity block = level.getBlockEntity(viewer.target);
        boolean rightBlock = viewer.kind == Kind.PORT ? block instanceof PortBlockEntity : block instanceof LogicCoreBlockEntity;
        return rightBlock && !block.isRemoved() && player.isWithinBlockInteractionRange(viewer.target, VIEWING_DISTANCE);
    }

    private <T extends BlockEntity> T usableBlockOrNull(ServerPlayer player, BlockPos target, Class<T> type, boolean reportRefusal) {
        if (!(player.level() instanceof ServerLevel level) || !level.isLoaded(target)) return null;
        BlockEntity block = level.getBlockEntity(target);
        if (!type.isInstance(block) || block.isRemoved()) {
            if (reportRefusal) feedback(player, target, EditorPayloads.Feedback.ERROR, "", "logicraft.editor.core_missing", "");
            return null;
        }
        if (!player.isWithinBlockInteractionRange(target, VIEWING_DISTANCE)) {
            if (reportRefusal) feedback(player, target, EditorPayloads.Feedback.ERROR, "", "logicraft.editor.too_far", "");
            return null;
        }
        if (player.isSpectator() || !level.mayInteract(player, target)) {
            if (reportRefusal) feedback(player, target, EditorPayloads.Feedback.ERROR, "", "logicraft.editor.cannot_edit", "");
            return null;
        }
        return type.cast(block);
    }

    private static void feedback(ServerPlayer player, BlockPos target, int kind, String hash, String messageKey, String argument) {
        String shortened = argument.length() > 1000 ? WholeCharacters.first(argument, 1000) + "…" : argument;
        Services.PLATFORM.sendToPlayer(player, new EditorPayloads.Feedback(target, kind, hash, messageKey, shortened));
    }

    public static Component statusText(EditorMessages.CoreStatus status) {
        return switch (status) {
            case RUNNING -> Component.translatable("logicraft.status.running").withStyle(ChatFormatting.GREEN);
            case OSCILLATING -> Component.translatable("logicraft.status.oscillating").withStyle(ChatFormatting.RED);
            case FAILED -> Component.translatable("logicraft.status.failed").withStyle(ChatFormatting.RED);
            case EMPTY -> Component.translatable("logicraft.status.empty").withStyle(ChatFormatting.GRAY);
        };
    }
}
