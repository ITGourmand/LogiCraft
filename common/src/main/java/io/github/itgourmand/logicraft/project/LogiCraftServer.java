package io.github.itgourmand.logicraft.project;

import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.block.LogicCoreBlockEntity;
import io.github.itgourmand.logicraft.block.PortBlockEntity;
import io.github.itgourmand.logicraft.circuit.CircuitLibrary;
import io.github.itgourmand.logicraft.component.PortLink;
import io.github.itgourmand.logicraft.engine.circ.CircFormatException;
import io.github.itgourmand.logicraft.engine.project.ProjectFiles;
import io.github.itgourmand.logicraft.engine.project.ProjectStore;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class LogiCraftServer {
    private static final int PROJECT_FOLDER_RESCAN_INTERVAL_TICKS = 200;
    private static final int IDLE_TICKS_BEFORE_UNLOADING_PROJECT = 1200;

    private static LogiCraftServer stateOfRunningServer;

    // Weak, like the ports of each project: this state outlives a world the player left, and must not keep that world in memory.
    private final WeakReference<MinecraftServer> server;
    private final ProjectStore store;
    private final ProjectSessions sessions;
    private final Map<UUID, ProjectRuntime> runtimes = new HashMap<>();
    private final Set<String> legacyCircuitHashesAlreadyAdopted = new HashSet<>();
    private long lastStepTick = Long.MIN_VALUE;

    private LogiCraftServer(MinecraftServer server) {
        this.server = new WeakReference<>(server);
        this.store = new ProjectStore(server.getWorldPath(LevelResource.ROOT).resolve(LogiCraft.MOD_ID).resolve("projects"));
        this.sessions = new ProjectSessions(this);
    }

    public static synchronized LogiCraftServer of(MinecraftServer server) {
        if (stateOfRunningServer == null || stateOfRunningServer.server.get() != server) stateOfRunningServer = new LogiCraftServer(server);
        return stateOfRunningServer;
    }

    public MinecraftServer server() {
        return Objects.requireNonNull(server.get(), "The server of this LogiCraft state has stopped");
    }

    public ProjectStore store() {
        return store;
    }

    public ProjectSessions sessions() {
        return sessions;
    }

    public long tick() {
        return server().getTickCount();
    }

    public ProjectRuntime runtime(UUID id) {
        ProjectRuntime runtime = runtimes.get(id);
        if (runtime == null) {
            if (store.find(id).isEmpty()) return null;
            runtime = new ProjectRuntime(id);
            runtime.load(store);
            runtimes.put(id, runtime);
        }
        runtime.lastUsedTick = tick();
        return runtime;
    }

    public ProjectRuntime reload(UUID id) {
        ProjectRuntime runtime = runtimes.get(id);
        if (runtime == null) return runtime(id);
        runtime.load(store);
        runtime.lastUsedTick = tick();
        return runtime;
    }

    public void reloadAll() {
        store.rescan();
        forgetVanishedProjects();
        for (ProjectRuntime runtime : runtimes.values()) runtime.load(store);
    }

    public void forget(UUID id) {
        ProjectRuntime runtime = runtimes.remove(id);
        if (runtime != null) runtime.stop();
    }

    // Whichever core or port ticks first steps every project, so no loader-specific tick event is needed.
    public void stepIfNeeded() {
        long tick = tick();
        if (tick == lastStepTick) return;
        lastStepTick = tick;
        if (tick % PROJECT_FOLDER_RESCAN_INTERVAL_TICKS == 0) {
            store.rescan();
            forgetVanishedProjects();
        }
        Set<UUID> watched = sessions.watchedProjects();
        Iterator<ProjectRuntime> running = runtimes.values().iterator();
        while (running.hasNext()) {
            ProjectRuntime runtime = running.next();
            boolean isWatched = watched.contains(runtime.id());
            if (runtime.hasPorts() || isWatched) {
                if (isWatched) runtime.lastUsedTick = tick;
                Optional<ProjectStore.Project> project = store.find(runtime.id());
                runtime.step(tick, project.map(ProjectStore.Project::clockTicks).orElse(1));
                if (runtime.hasPorts()) runtime.lastUsedTick = tick;
            } else if (tick - runtime.lastUsedTick > IDLE_TICKS_BEFORE_UNLOADING_PROJECT) {
                running.remove();
            }
        }
        sessions.afterStep(tick);
    }

    private void forgetVanishedProjects() {
        if (!store.healthy()) return;
        Iterator<Map.Entry<UUID, ProjectRuntime>> entries = runtimes.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<UUID, ProjectRuntime> entry = entries.next();
            if (store.find(entry.getKey()).isPresent()) continue;
            entry.getValue().stop();
            entries.remove();
        }
    }

    public void portTicked(PortBlockEntity port, ServerLevel level) {
        stepIfNeeded();
        PortLink link = port.link().orElse(null);
        if (link == null) {
            port.showBlank();
            return;
        }
        Optional<ProjectStore.Project> project = store.find(link.projectId());
        if (project.isEmpty()) {
            if (store.healthy()) port.setLink(null);
            else port.showUnpowered();
            return;
        }
        if (!project.get().name().equals(link.projectName())) port.setLink(link.withProjectName(project.get().name()));
        ProjectRuntime runtime = runtime(link.projectId());
        if (runtime != null) runtime.attach(port, tick());
    }

    public void adoptLegacyCircuit(LogicCoreBlockEntity.LegacyCircuit legacy) {
        if (!legacyCircuitHashesAlreadyAdopted.add(legacy.circuitHash())) return;
        String circXml = CircuitLibrary.readLegacyCircuit(server(), legacy.circuitHash());
        if (circXml.isEmpty()) return;
        try {
            ProjectFiles.Loaded loaded = ProjectFiles.assemble(Map.of(ProjectFiles.MAIN, circXml));
            Map<String, String> files = ProjectFiles.write(loaded.project(), loaded.originalXml());
            String base = legacy.label().isBlank() ? stem(legacy.sourceFileName()) : legacy.label();
            ProjectStore.Project project = store.create(freeProjectName(base), files);
            store.setClockTicks(project.id(), legacy.clockTicks());
            LogiCraft.LOG.info("The circuit of an older logic core became the project {}", project.name());
        } catch (CircFormatException | ProjectStore.ProjectException failed) {
            LogiCraft.LOG.warn("Cannot turn the circuit {} of an older logic core into a project: {}", legacy.circuitHash(), failed.getMessage());
        }
    }

    public String freeProjectName(String requested) {
        String base = ProjectFiles.cleanName(requested);
        if (base == null) base = "circuit";
        Set<String> taken = new HashSet<>();
        for (ProjectStore.Project project : store.projects()) taken.add(project.name());
        return ProjectFiles.freeName(base, taken);
    }

    private static String stem(String fileName) {
        String name = fileName == null ? "" : fileName.strip();
        if (name.toLowerCase(Locale.ROOT).endsWith(ProjectFiles.EXTENSION)) name = name.substring(0, name.length() - ProjectFiles.EXTENSION.length());
        return name;
    }
}
