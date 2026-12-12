package io.github.itgourmand.logicraft.engine.circ;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircAppearance;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircAppearancePort;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircCircuit;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import io.github.itgourmand.logicraft.engine.geometry.Facing;
import io.github.itgourmand.logicraft.engine.geometry.GridPoint;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CircFileReader {
    public static final int MAXIMUM_FILE_LENGTH = 8 * 1024 * 1024;

    private CircFileReader() {
    }

    public static CircProject read(String circXml) throws CircFormatException {
        if (circXml.length() > MAXIMUM_FILE_LENGTH) {
            throw new CircFormatException("The .circ file is larger than " + MAXIMUM_FILE_LENGTH + " characters");
        }
        try {
            return readProject(parseSecurely(circXml).getDocumentElement());
        } catch (RuntimeException malformed) {
            throw new CircFormatException("The .circ file holds a value LogiCraft cannot read: " + malformed.getMessage());
        }
    }

    private static CircProject readProject(Element projectElement) throws CircFormatException {
        if (!projectElement.getTagName().equals("project")) {
            throw new CircFormatException("The root element is <" + projectElement.getTagName() + ">, expected <project>");
        }
        String declaredSource = projectElement.getAttribute("source");
        LogisimVersion sourceVersion = LogisimVersion.parse(declaredSource);

        Map<String, String> libraryDescriptorByName = new HashMap<>();
        for (Element libraryElement : childElements(projectElement, "lib")) {
            libraryDescriptorByName.put(libraryElement.getAttribute("name"), libraryElement.getAttribute("desc"));
        }
        boolean needsWiringLibraryRepair = needsWiringLibraryRepair(declaredSource, libraryDescriptorByName);

        List<CircCircuit> circuits = new ArrayList<>();
        for (Element circuitElement : childElements(projectElement, "circuit")) {
            circuits.add(readCircuit(circuitElement, libraryDescriptorByName, needsWiringLibraryRepair));
        }

        String mainCircuitName = null;
        for (Element mainElement : childElements(projectElement, "main")) {
            mainCircuitName = mainElement.getAttribute("name");
        }

        Map<String, String> options = new LinkedHashMap<>();
        for (Element optionsElement : childElements(projectElement, "options")) {
            options.putAll(readAttributeElements(optionsElement));
        }
        return new CircProject(sourceVersion, List.copyOf(circuits), mainCircuitName, Map.copyOf(options));
    }

    static boolean needsWiringLibraryRepair(String declaredSource, Map<String, String> libraryDescriptorByName) {
        boolean predatesWiringLibrary = declaredSource.isBlank() || !LogisimVersion.parse(declaredSource).isAtLeast(2, 6, 3, 0);
        return predatesWiringLibrary && !libraryDescriptorByName.containsValue("#Wiring");
    }

    private static CircCircuit readCircuit(Element circuitElement, Map<String, String> libraryDescriptorByName,
                                           boolean needsWiringLibraryRepair) throws CircFormatException {
        String circuitName = circuitElement.getAttribute("name");
        List<CircComponent> components = new ArrayList<>();
        List<CircWire> wires = new ArrayList<>();
        CircAppearance customAppearance = null;
        for (Element child : childElements(circuitElement, null)) {
            switch (child.getTagName()) {
                case "comp" -> components.add(readComponent(child, circuitName, libraryDescriptorByName, needsWiringLibraryRepair));
                case "wire" -> {
                    GridPoint from = parsePoint(child.getAttribute("from"), circuitName);
                    GridPoint to = parsePoint(child.getAttribute("to"), circuitName);
                    if (!from.equals(to)) wires.add(new CircWire(from, to));
                }
                case "appear" -> customAppearance = readAppearance(child);
                default -> {
                }
            }
        }
        return new CircCircuit(circuitName, List.copyOf(components), List.copyOf(wires), customAppearance);
    }

    static final java.util.Set<String> TOOLS_STAYING_IN_BASE =
            java.util.Set.of("Poke Tool", "Edit Tool", "Select Tool", "Wiring Tool", "Text Tool", "Menu Tool", "Text");

    private static CircComponent readComponent(Element componentElement, String circuitName,
                                               Map<String, String> libraryDescriptorByName,
                                               boolean needsWiringLibraryRepair) throws CircFormatException {
        String componentName = componentElement.getAttribute("name");
        if (componentName.isEmpty()) throw new CircFormatException("A component without name in circuit " + circuitName);
        String libraryName = componentElement.getAttribute("lib");
        String libraryDescriptor = null;
        if (!libraryName.isEmpty()) {
            libraryDescriptor = libraryDescriptorByName.get(libraryName);
            if (libraryDescriptor == null) {
                throw new CircFormatException("Component " + componentName + " in " + circuitName + " uses undeclared library " + libraryName);
            }
            if (needsWiringLibraryRepair) {
                boolean movedFromBase = libraryDescriptor.equals("#Base") && !TOOLS_STAYING_IN_BASE.contains(componentName);
                boolean movedFromGates = libraryDescriptor.equals("#Gates") && componentName.equals("Constant");
                if (movedFromBase || movedFromGates) libraryDescriptor = "#Wiring";
            }
        }
        GridPoint location = parsePoint(componentElement.getAttribute("loc"), circuitName);
        return new CircComponent(libraryDescriptor, componentName, location, readAttributeElements(componentElement));
    }

    private static CircAppearance readAppearance(Element appearElement) {
        GridPoint anchor = null;
        Facing anchorFacing = Facing.EAST;
        List<CircAppearancePort> ports = new ArrayList<>();
        for (Element shape : childElements(appearElement, null)) {
            String tag = shape.getTagName();
            if (tag.equals("circ-anchor") || tag.equals("circ-origin")) {
                anchor = centerOf(shape);
                if (shape.hasAttribute("facing")) anchorFacing = Facing.parse(shape.getAttribute("facing"));
            } else if (tag.equals("circ-port")) {
                String[] pinCoordinates = shape.getAttribute("pin").split(",");
                GridPoint pinLocation = new GridPoint(Integer.parseInt(pinCoordinates[0].trim()), Integer.parseInt(pinCoordinates[1].trim()));
                ports.add(new CircAppearancePort(centerOf(shape), pinLocation));
            }
        }
        return new CircAppearance(anchor, anchorFacing, List.copyOf(ports));
    }

    private static GridPoint centerOf(Element shape) {
        double x = Double.parseDouble(shape.getAttribute("x"));
        double y = Double.parseDouble(shape.getAttribute("y"));
        double width = Double.parseDouble(shape.getAttribute("width"));
        double height = Double.parseDouble(shape.getAttribute("height"));
        return new GridPoint((int) Math.round(x + width / 2), (int) Math.round(y + height / 2));
    }

    private static Map<String, String> readAttributeElements(Element parent) {
        Map<String, String> attributes = new LinkedHashMap<>();
        for (Element attributeElement : childElements(parent, "a")) {
            if (!attributeElement.hasAttribute("name")) continue;
            String value = attributeElement.hasAttribute("val") ? attributeElement.getAttribute("val") : attributeElement.getTextContent();
            attributes.put(attributeElement.getAttribute("name"), value);
        }
        return attributes;
    }

    private static GridPoint parsePoint(String text, String circuitName) throws CircFormatException {
        try {
            return GridPoint.parse(text);
        } catch (RuntimeException parseFailure) {
            throw new CircFormatException("Bad location '" + text + "' in circuit " + circuitName);
        }
    }

    private static List<Element> childElements(Element parent, String tagNameOrNull) {
        List<Element> elements = new ArrayList<>();
        NodeList children = parent.getChildNodes();
        for (int childIndex = 0; childIndex < children.getLength(); childIndex++) {
            Node child = children.item(childIndex);
            if (child instanceof Element element && (tagNameOrNull == null || element.getTagName().equals(tagNameOrNull))) {
                elements.add(element);
            }
        }
        return elements;
    }

    static Document parseSecurely(String circXml) throws CircFormatException {
        try {
            // Another mod may bring its own XML parser, which need not know these safety features: the JDK's always does.
            DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(null);
            return builder.parse(new ByteArrayInputStream(circXml.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception parseFailure) {
            throw new CircFormatException("The .circ file is not valid XML: " + parseFailure.getMessage());
        }
    }
}
