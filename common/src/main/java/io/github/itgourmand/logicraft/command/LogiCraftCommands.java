package io.github.itgourmand.logicraft.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.circuit.CircuitLibrary;
import io.github.itgourmand.logicraft.engine.circ.CircFormatException;
import io.github.itgourmand.logicraft.engine.project.CircuitFileImport;
import io.github.itgourmand.logicraft.engine.project.ProjectFiles;
import io.github.itgourmand.logicraft.engine.project.ProjectStore;
import io.github.itgourmand.logicraft.platform.Services;
import io.github.itgourmand.logicraft.project.LogiCraftServer;
import io.github.itgourmand.logicraft.project.ProjectRuntime;
import io.github.itgourmand.logicraft.project.ProjectSessions;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

public final class LogiCraftCommands {
    private static final Predicate<CommandSourceStack> OPERATORS = Commands.hasPermission(Commands.LEVEL_GAMEMASTERS);

    private LogiCraftCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(LogiCraft.MOD_ID)
                .then(Commands.literal("list").executes(LogiCraftCommands::listFiles))
                .then(Commands.literal("import").requires(LogiCraftCommands::mayManageProjects)
                        .then(Commands.argument("file", StringArgumentType.greedyString())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(CircuitLibrary.availableFiles(), builder))
                                .executes(LogiCraftCommands::importFile)))
                .then(Commands.literal("projects").executes(LogiCraftCommands::listProjects))
                .then(Commands.literal("clock").requires(LogiCraftCommands::mayManageProjects)
                        .then(Commands.argument("ticks", IntegerArgumentType.integer(0, ProjectStore.MAXIMUM_CLOCK_TICKS))
                                .then(Commands.argument("project", StringArgumentType.greedyString())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(projectNames(context.getSource()), builder))
                                        .executes(LogiCraftCommands::setClock))))
                .then(Commands.literal("reload").requires(LogiCraftCommands::mayManageProjects).executes(LogiCraftCommands::reload)));
    }

    // Whoever plays alone manages their own world, even without cheats; on a server or a world open to others, operators do.
    private static boolean mayManageProjects(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        boolean playsAlone = server != null && !server.isDedicatedServer() && !server.isPublished();
        return playsAlone || OPERATORS.test(source);
    }

    private static String folderShownTo(CommandSourceStack source, Path folder) {
        Path whole = folder.toAbsolutePath().normalize();
        if (mayManageProjects(source)) return whole.toString();
        Path game = Services.PLATFORM.gameDirectory().toAbsolutePath().normalize();
        return (whole.startsWith(game) ? game.relativize(whole) : whole.getFileName()).toString();
    }

    private static String importFolderShownTo(CommandSourceStack source) {
        try {
            return folderShownTo(source, CircuitLibrary.importFolder());
        } catch (IOException unavailable) {
            return CircuitLibrary.importFolderText();
        }
    }

    private static LogiCraftServer world(CommandSourceStack source) {
        return LogiCraftServer.of(source.getServer());
    }

    private static List<String> projectNames(CommandSourceStack source) {
        return world(source).store().projects().stream().map(ProjectStore.Project::name).toList();
    }

    private static int listFiles(CommandContext<CommandSourceStack> context) {
        List<String> files = CircuitLibrary.availableFiles();
        String folder = importFolderShownTo(context.getSource());
        if (files.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.translatable("logicraft.command.list_empty", folder), false);
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.translatable("logicraft.command.list_header", folder), false);
        for (String file : files) context.getSource().sendSuccess(() -> Component.literal(" • " + file), false);
        return files.size();
    }

    private static int importFile(CommandContext<CommandSourceStack> context) {
        String fileName = StringArgumentType.getString(context, "file").strip();
        LogiCraftServer world = world(context.getSource());
        try {
            ProjectFiles.Loaded loaded = ProjectFiles.assemble(CircuitFileImport.withLibraries(fileName, CircuitLibrary::readImportFile));
            Map<String, String> files = ProjectFiles.write(loaded.project(), loaded.originalXml());
            String stem = fileName.substring(0, fileName.length() - ProjectFiles.EXTENSION.length());
            ProjectStore.Project project = world.store().create(world.freeProjectName(stem), files);
            ProjectRuntime runtime = world.runtime(project.id());
            int modules = files.size() - 1;
            context.getSource().sendSuccess(() -> Component.translatable("logicraft.command.imported", fileName, project.name(), modules)
                    .withStyle(ChatFormatting.GREEN), true);
            if (runtime != null && !runtime.failure().isEmpty()) {
                context.getSource().sendFailure(Component.translatable("logicraft.command.project_failed", project.name(), runtime.failure()));
            }
            return 1;
        } catch (IOException | CircFormatException failed) {
            context.getSource().sendFailure(Component.translatable("logicraft.command.load_failed", fileName, String.valueOf(failed.getMessage())));
        } catch (ProjectStore.ProjectException refused) {
            context.getSource().sendFailure(Component.translatable(refused.messageKey(), refused.argument()));
        }
        return 0;
    }

    private static int listProjects(CommandContext<CommandSourceStack> context) {
        LogiCraftServer world = world(context.getSource());
        world.store().rescan();
        List<ProjectStore.Project> projects = world.store().projects();
        String folder = folderShownTo(context.getSource(), world.store().root());
        if (projects.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.translatable("logicraft.command.projects_empty", folder), false);
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.translatable("logicraft.command.projects_header", folder), false);
        for (ProjectStore.Project project : projects) {
            ProjectRuntime runtime = world.runtime(project.id());
            if (runtime == null) continue;
            context.getSource().sendSuccess(() -> Component.translatable("logicraft.command.project_line", project.name(),
                    ProjectSessions.statusText(runtime.status()), runtime.moduleCount(), runtime.portCount(), project.clockTicks()), false);
        }
        return projects.size();
    }

    private static int setClock(CommandContext<CommandSourceStack> context) {
        int ticks = IntegerArgumentType.getInteger(context, "ticks");
        String name = StringArgumentType.getString(context, "project").strip();
        LogiCraftServer world = world(context.getSource());
        Optional<ProjectStore.Project> project = world.store().projects().stream().filter(candidate -> ProjectFiles.sameName(candidate.name(), name)).findFirst();
        if (project.isEmpty()) {
            context.getSource().sendFailure(Component.translatable("logicraft.command.no_project", name));
            return 0;
        }
        try {
            ProjectStore.Project changed = world.store().setClockTicks(project.get().id(), ticks);
            context.getSource().sendSuccess(() -> Component.translatable("logicraft.command.clock_set", changed.name(), changed.clockTicks()), true);
            return 1;
        } catch (ProjectStore.ProjectException refused) {
            context.getSource().sendFailure(Component.translatable(refused.messageKey(), refused.argument()));
            return 0;
        }
    }

    private static int reload(CommandContext<CommandSourceStack> context) {
        LogiCraftServer world = world(context.getSource());
        world.reloadAll();
        int count = world.store().projects().size();
        context.getSource().sendSuccess(() -> Component.translatable("logicraft.command.reloaded", count), true);
        return count;
    }
}
