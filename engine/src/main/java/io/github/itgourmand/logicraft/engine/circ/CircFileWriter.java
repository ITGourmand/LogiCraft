package io.github.itgourmand.logicraft.engine.circ;

import io.github.itgourmand.logicraft.engine.circ.CircProject.CircCircuit;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircComponent;
import io.github.itgourmand.logicraft.engine.circ.CircProject.CircWire;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class CircFileWriter {
    public static final String WRITTEN_LOGISIM_VERSION = "2.7.1";

    private static final List<String> BUILT_IN_LIBRARIES = List.of("#Wiring", "#Gates", "#Plexers", "#Arithmetic", "#Memory", "#I/O", "#Base");

    private CircFileWriter() {
    }

    public static String writeNewProject(CircCircuit circuit) {
        try {
            Document document = CircFileReader.parseSecurely(newProjectTemplate(circuit.name()));
            replaceCircuitIn(document, circuit);
            return serialize(document);
        } catch (CircFormatException impossible) {
            throw new IllegalStateException("The built-in project template is invalid", impossible);
        }
    }

    public static String replaceCircuit(String originalCircXml, CircCircuit circuit) throws CircFormatException {
        Document document = CircFileReader.parseSecurely(originalCircXml);
        if (!document.getDocumentElement().getTagName().equals("project")) {
            throw new CircFormatException("The root element is not <project>");
        }
        replaceCircuitIn(document, circuit);
        return serialize(document);
    }

    /**
     * The file reduced to one of its circuits, under the name of the module it becomes: what Logisim drew for it
     * (its appearance) and the options of its file are in the file's text only, so they are kept by keeping that text.
     */
    public static String keepOnlyCircuit(String originalCircXml, String circuitName, String moduleName) throws CircFormatException {
        Document document = CircFileReader.parseSecurely(originalCircXml);
        Element project = document.getDocumentElement();
        if (!project.getTagName().equals("project")) throw new CircFormatException("The root element is not <project>");
        Element kept = findCircuit(project, circuitName);
        if (kept == null) throw new CircFormatException("No circuit " + circuitName);
        for (Element circuit : childElements(project, "circuit")) if (circuit != kept) project.removeChild(circuit);
        kept.setAttribute("name", moduleName);
        for (Element attribute : childElements(kept, "a")) {
            if (attribute.getAttribute("name").equals("circuit")) attribute.setAttribute("val", moduleName);
        }
        List<Element> mains = childElements(project, "main");
        if (mains.isEmpty()) {
            Element main = document.createElement("main");
            main.setAttribute("name", moduleName);
            project.insertBefore(main, kept);
        } else {
            for (Element main : mains) main.setAttribute("name", moduleName);
        }
        return serialize(document);
    }

    private static String newProjectTemplate(String mainCircuitName) {
        StringBuilder template = new StringBuilder();
        template.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n");
        template.append("<project source=\"").append(WRITTEN_LOGISIM_VERSION).append("\" version=\"1.0\">\n");
        template.append("This file is intended to be loaded by Logisim (http://www.cburch.com/logisim/).\n");
        for (int libraryIndex = 0; libraryIndex < BUILT_IN_LIBRARIES.size(); libraryIndex++) {
            template.append("<lib desc=\"").append(BUILT_IN_LIBRARIES.get(libraryIndex)).append("\" name=\"").append(libraryIndex).append("\"/>\n");
        }
        template.append("<main name=\"").append(escapeAttribute(mainCircuitName)).append("\"/>\n");
        template.append("""
                <options>
                <a name="gateUndefined" val="ignore"/>
                <a name="simlimit" val="1000"/>
                <a name="simrand" val="0"/>
                </options>
                <mappings>
                <tool lib="6" map="Button2" name="Menu Tool"/>
                <tool lib="6" map="Button3" name="Menu Tool"/>
                <tool lib="6" map="Ctrl Button1" name="Menu Tool"/>
                </mappings>
                <toolbar>
                <tool lib="6" name="Poke Tool"/>
                <tool lib="6" name="Edit Tool"/>
                <tool lib="6" name="Text Tool"/>
                <sep/>
                <tool lib="0" name="Pin"><a name="tristate" val="false"/></tool>
                <tool lib="0" name="Pin"><a name="facing" val="west"/><a name="output" val="true"/><a name="labelloc" val="east"/></tool>
                <tool lib="1" name="NOT Gate"/>
                <tool lib="1" name="AND Gate"/>
                <tool lib="1" name="OR Gate"/>
                </toolbar>
                """);
        template.append("<circuit name=\"").append(escapeAttribute(mainCircuitName)).append("\">\n");
        template.append("<a name=\"circuit\" val=\"").append(escapeAttribute(mainCircuitName)).append("\"/>\n");
        template.append("""
                <a name="clabel" val=""/>
                <a name="clabelup" val="east"/>
                <a name="clabelfont" val="SansSerif plain 12"/>
                </circuit>
                </project>
                """);
        return template.toString();
    }

    private static void replaceCircuitIn(Document document, CircCircuit circuit) {
        Element project = document.getDocumentElement();
        Map<String, String> libraryNameByDescriptor = new HashMap<>();
        Set<String> usedLibraryNames = new HashSet<>();
        Element lastLibrary = null;
        for (Element library : childElements(project, "lib")) {
            libraryNameByDescriptor.putIfAbsent(library.getAttribute("desc"), library.getAttribute("name"));
            usedLibraryNames.add(library.getAttribute("name"));
            lastLibrary = library;
        }

        boolean wiringLivesInLegacyBase = CircFileReader.needsWiringLibraryRepair(project.getAttribute("source"), libraryDescriptorByName(project));

        Element circuitElement = findCircuit(project, circuit.name());
        if (circuitElement == null) {
            circuitElement = document.createElement("circuit");
            circuitElement.setAttribute("name", circuit.name());
            project.appendChild(circuitElement);
        }
        Set<String> previousPins = pinSignatures(circuitElement, libraryDescriptorByName(project), wiringLivesInLegacyBase ? "#Base" : "#Wiring");
        for (Element child : childElements(circuitElement, null)) {
            if (child.getTagName().equals("comp") || child.getTagName().equals("wire")) circuitElement.removeChild(child);
        }
        if (!previousPins.equals(pinSignatures(circuit))) {
            for (Element appearance : childElements(circuitElement, "appear")) circuitElement.removeChild(appearance);
        }

        for (CircWire wire : circuit.wires()) {
            Element wireElement = document.createElement("wire");
            wireElement.setAttribute("from", wire.from().toString());
            wireElement.setAttribute("to", wire.to().toString());
            circuitElement.appendChild(wireElement);
        }
        for (CircComponent component : circuit.components()) {
            Element componentElement = document.createElement("comp");
            if (!component.isLocalSubcircuit()) {
                String descriptor = wiringLivesInLegacyBase && component.libraryDescriptor().equals("#Wiring") ? "#Base" : component.libraryDescriptor();
                String libraryName = libraryNameByDescriptor.get(descriptor);
                if (libraryName == null) {
                    libraryName = nextFreeLibraryName(usedLibraryNames);
                    Element library = document.createElement("lib");
                    library.setAttribute("desc", descriptor);
                    library.setAttribute("name", libraryName);
                    project.insertBefore(library, lastLibrary == null ? project.getFirstChild() : lastLibrary.getNextSibling());
                    lastLibrary = library;
                    libraryNameByDescriptor.put(descriptor, libraryName);
                    usedLibraryNames.add(libraryName);
                }
                componentElement.setAttribute("lib", libraryName);
            }
            componentElement.setAttribute("loc", component.location().toString());
            componentElement.setAttribute("name", component.name());
            for (Map.Entry<String, String> attribute : component.attributes().entrySet()) {
                Element attributeElement = document.createElement("a");
                attributeElement.setAttribute("name", attribute.getKey());
                attributeElement.setAttribute("val", attribute.getValue());
                componentElement.appendChild(attributeElement);
            }
            circuitElement.appendChild(componentElement);
        }
        removeLibrariesNoLongerUsed(project);
    }

    // Logisim refuses to open a file whose file# library is missing, and a module may outlive the one it stopped using.
    // It does not know LogiCraft's own library either, so a file that stopped using it opens in Logisim again.
    private static void removeLibrariesNoLongerUsed(Element project) {
        Set<String> usedLibraryNames = new HashSet<>();
        for (Element circuit : childElements(project, "circuit")) {
            for (Element component : childElements(circuit, "comp")) usedLibraryNames.add(component.getAttribute("lib"));
        }
        for (Element library : childElements(project, "lib")) {
            String descriptor = library.getAttribute("desc");
            boolean onlyNeededWhileUsed = descriptor.startsWith("file#") || descriptor.equals(CircProject.LOGICRAFT_LIBRARY);
            if (onlyNeededWhileUsed && !usedLibraryNames.contains(library.getAttribute("name"))) project.removeChild(library);
        }
    }

    private static Map<String, String> libraryDescriptorByName(Element project) {
        Map<String, String> descriptorByName = new HashMap<>();
        for (Element library : childElements(project, "lib")) descriptorByName.put(library.getAttribute("name"), library.getAttribute("desc"));
        return descriptorByName;
    }

    private static Set<String> pinSignatures(Element circuitElement, Map<String, String> descriptorByName, String pinLibraryDescriptor) {
        Set<String> signatures = new HashSet<>();
        for (Element component : childElements(circuitElement, "comp")) {
            if (!pinLibraryDescriptor.equals(descriptorByName.get(component.getAttribute("lib"))) || !component.getAttribute("name").equals("Pin")) continue;
            String facing = "east";
            for (Element attribute : childElements(component, "a")) {
                if (attribute.getAttribute("name").equals("facing")) facing = attribute.getAttribute("val");
            }
            signatures.add(component.getAttribute("loc").replace(" ", "") + facing);
        }
        return signatures;
    }

    private static Set<String> pinSignatures(CircCircuit circuit) {
        Set<String> signatures = new HashSet<>();
        for (CircComponent component : circuit.components()) {
            if ("#Wiring".equals(component.libraryDescriptor()) && component.name().equals("Pin")) {
                signatures.add(component.location() + component.attributes().getOrDefault("facing", "east"));
            }
        }
        return signatures;
    }

    private static String nextFreeLibraryName(Set<String> usedNames) {
        int candidate = 0;
        while (usedNames.contains(String.valueOf(candidate))) candidate++;
        return String.valueOf(candidate);
    }

    private static Element findCircuit(Element project, String name) {
        for (Element circuit : childElements(project, "circuit")) {
            if (circuit.getAttribute("name").equals(name)) return circuit;
        }
        return null;
    }

    private static List<Element> childElements(Element parent, String tagNameOrNull) {
        List<Element> elements = new ArrayList<>();
        NodeList children = parent.getChildNodes();
        for (int childIndex = 0; childIndex < children.getLength(); childIndex++) {
            Node child = children.item(childIndex);
            if (child instanceof Element element && (tagNameOrNull == null || element.getTagName().equals(tagNameOrNull))) elements.add(element);
        }
        return elements;
    }

    // Without the indentation text, a file written, read and written again comes out byte for byte the same.
    private static void removeWhitespaceText(Node node) {
        NodeList children = node.getChildNodes();
        boolean projectLevel = node.getParentNode() != null && node.getParentNode().getNodeType() == Node.DOCUMENT_NODE;
        for (int childIndex = children.getLength() - 1; childIndex >= 0; childIndex--) {
            Node child = children.item(childIndex);
            if (child.getNodeType() == Node.TEXT_NODE && child.getTextContent().isBlank()) node.removeChild(child);
            else if (child.getNodeType() == Node.TEXT_NODE && projectLevel) child.setTextContent(child.getTextContent().strip());
            else if (child.getNodeType() == Node.ELEMENT_NODE) removeWhitespaceText(child);
        }
    }

    private static String serialize(Document document) {
        removeWhitespaceText(document.getDocumentElement());
        try {
            TransformerFactory factory = TransformerFactory.newDefaultInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Transformer transformer = factory.newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");
            document.setXmlStandalone(false);
            StringWriter output = new StringWriter();
            transformer.transform(new DOMSource(document), new StreamResult(output));
            return output.toString();
        } catch (TransformerException failure) {
            throw new IllegalStateException("Cannot write the .circ document", failure);
        }
    }

    private static String escapeAttribute(String text) {
        return text.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
