package io.github.itgourmand.logicraft.engine.simulation;

import io.github.itgourmand.logicraft.engine.catalog.ComponentModel;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import io.github.itgourmand.logicraft.engine.value.LogicValue;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

final class CompiledNetwork {
    enum ElementKind {BEHAVIOUR, ROOT_INPUT_PIN, ROOT_OUTPUT_PIN, INNER_INPUT_PIN, INNER_OUTPUT_PIN, SUBCIRCUIT}

    final int elementCount;
    final ElementKind[] elementKinds;
    final int[] elementSlotBase;
    final int[][] elementPortNets;
    final boolean[][] elementPortConnected;
    final int[][] elementPortReadWidths;
    final Supplier<ComponentBehaviour>[] behaviourFactories;
    final ComponentModel.Pin[] pinModels;
    final int[] innerPinOwnerSubcircuit;
    final int[][] subcircuitChildPins;

    final int slotCount;
    final int[] slotNet;

    final int netCount;
    final int[] netWidth;
    final boolean[] netValid;
    final boolean[] netWired;
    final int[][] netThreads;
    final int[][] netElements;
    final int[][] netSlots;

    final int threadCount;
    final long[][] threadContributions;
    final LogicValue[] threadPull;
    final int[][] threadNets;

    final List<PinDescriptor> inputPins;
    final List<PinDescriptor> outputPins;
    final Map<GridPoint, Integer> rootNetByLocation;
    final SimulationOptions options;

    CompiledNetwork(int elementCount, ElementKind[] elementKinds, int[] elementSlotBase, int[][] elementPortNets,
                    boolean[][] elementPortConnected, int[][] elementPortReadWidths, Supplier<ComponentBehaviour>[] behaviourFactories,
                    ComponentModel.Pin[] pinModels, int[] innerPinOwnerSubcircuit, int[][] subcircuitChildPins,
                    int slotCount, int[] slotNet,
                    int netCount, int[] netWidth, boolean[] netValid, boolean[] netWired, int[][] netThreads,
                    int[][] netElements, int[][] netSlots,
                    int threadCount, long[][] threadContributions, LogicValue[] threadPull, int[][] threadNets,
                    List<PinDescriptor> inputPins, List<PinDescriptor> outputPins, Map<GridPoint, Integer> rootNetByLocation,
                    SimulationOptions options) {
        this.elementCount = elementCount;
        this.elementKinds = elementKinds;
        this.elementSlotBase = elementSlotBase;
        this.elementPortNets = elementPortNets;
        this.elementPortConnected = elementPortConnected;
        this.elementPortReadWidths = elementPortReadWidths;
        this.behaviourFactories = behaviourFactories;
        this.pinModels = pinModels;
        this.innerPinOwnerSubcircuit = innerPinOwnerSubcircuit;
        this.subcircuitChildPins = subcircuitChildPins;
        this.slotCount = slotCount;
        this.slotNet = slotNet;
        this.netCount = netCount;
        this.netWidth = netWidth;
        this.netValid = netValid;
        this.netWired = netWired;
        this.netThreads = netThreads;
        this.netElements = netElements;
        this.netSlots = netSlots;
        this.threadCount = threadCount;
        this.threadContributions = threadContributions;
        this.threadPull = threadPull;
        this.threadNets = threadNets;
        this.inputPins = inputPins;
        this.outputPins = outputPins;
        this.rootNetByLocation = rootNetByLocation;
        this.options = options;
    }
}
