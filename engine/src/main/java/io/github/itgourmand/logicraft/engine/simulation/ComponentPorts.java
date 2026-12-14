package io.github.itgourmand.logicraft.engine.simulation;

import io.github.itgourmand.logicraft.engine.catalog.AttributeReader;
import io.github.itgourmand.logicraft.engine.catalog.ComponentCatalog;
import io.github.itgourmand.logicraft.engine.catalog.ComponentModel;
import io.github.itgourmand.logicraft.engine.catalog.PortSpec;
import io.github.itgourmand.logicraft.engine.circ.CircProject;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircCircuit;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class ComponentPorts {
    private ComponentPorts() {
    }

    public static List<GridPoint> offsetsOf(CircComponent component, CircProject project) {
        ComponentModel model;
        try {
            model = ComponentCatalog.modelFor(component, project.sourceVersion());
        } catch (RuntimeException unsupported) {
            return List.of();
        }
        return switch (model) {
            case ComponentModel.Active active -> offsetsOf(active.ports());
            case ComponentModel.Passive passive -> offsetsOf(passive.ports());
            case ComponentModel.Pin pin -> List.of(GridPoint.ORIGIN);
            case ComponentModel.Tunnel tunnel -> List.of(GridPoint.ORIGIN);
            case ComponentModel.PullResistor pull -> List.of(GridPoint.ORIGIN);
            case ComponentModel.Splitter splitter -> List.copyOf(splitter.endOffsets());
            case ComponentModel.Subcircuit subcircuit -> subcircuitOffsets(subcircuit, project);
            case ComponentModel.Decoration decoration -> List.of();
        };
    }

    private static List<GridPoint> offsetsOf(List<PortSpec> ports) {
        List<GridPoint> offsets = new ArrayList<>(ports.size());
        for (PortSpec port : ports) offsets.add(port.offset());
        return offsets;
    }

    private static List<GridPoint> subcircuitOffsets(ComponentModel.Subcircuit subcircuit, CircProject project) {
        Optional<CircCircuit> child = project.findCircuit(subcircuit.circuitName());
        List<SubcircuitPortLayout.ChildPin> childPins = child.isEmpty() ? null : childPins(child.get());
        if (childPins == null) return List.of();
        List<GridPoint> offsets = new ArrayList<>();
        for (SubcircuitPortLayout.PlacedPort placed : SubcircuitPortLayout.portsFor(childPins, child.get().customAppearance(), subcircuit.facing(), subcircuit.compactLength())) {
            offsets.add(placed.offset());
        }
        return offsets;
    }

    public static Optional<SubcircuitPortLayout.Body> subcircuitBody(CircComponent component, CircProject project) {
        if (!component.isLocalSubcircuit()) return Optional.empty();
        ComponentModel model;
        try {
            model = ComponentCatalog.modelFor(component, project.sourceVersion());
        } catch (RuntimeException unsupported) {
            return Optional.empty();
        }
        if (!(model instanceof ComponentModel.Subcircuit subcircuit)) return Optional.empty();
        Optional<CircCircuit> child = project.findCircuit(subcircuit.circuitName());
        List<SubcircuitPortLayout.ChildPin> childPins = child.isEmpty() ? null : childPins(child.get());
        if (childPins == null) return Optional.empty();
        return Optional.ofNullable(SubcircuitPortLayout.defaultBody(childPins, child.get().customAppearance(), subcircuit.facing(), subcircuit.compactLength()));
    }

    private static List<SubcircuitPortLayout.ChildPin> childPins(CircCircuit child) {
        List<SubcircuitPortLayout.ChildPin> childPins = new ArrayList<>();
        for (CircComponent childComponent : child.components()) {
            if ("#Wiring".equals(childComponent.libraryDescriptor()) && childComponent.name().equals("Pin")) {
                AttributeReader attributes = new AttributeReader(childComponent.attributes(), childComponent.describe());
                try {
                    childPins.add(new SubcircuitPortLayout.ChildPin(childComponent.location(), attributes.facing("facing", Facing.EAST)));
                } catch (RuntimeException badFacing) {
                    return null;
                }
            }
        }
        return childPins;
    }
}
