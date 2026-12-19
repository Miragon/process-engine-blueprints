package io.miragon.common.architecture;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * The rules a static-analysis tool reported per fixture, read from its XML report: every fixture file appears, a clean
 * one with no rules, so a fixture missing from the expectations fails too.
 */
final class ReportedFindings {

    private ReportedFindings() {
    }

    static Map<String, Set<String>> read(Path report, Path fixtures, String findingElement, String ruleAttribute,
            UnaryOperator<String> ruleName) {
        Path fixtureRoot = realPath(fixtures);
        Map<String, Set<String>> rulesByFixture = new TreeMap<>();
        try (Stream<Path> files = Files.walk(fixtureRoot)) {
            files.filter(Files::isRegularFile).forEach(file -> rulesByFixture.put(relativeName(fixtureRoot, file), new TreeSet<>()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        NodeList files = parse(report).getElementsByTagName("file");
        elements(files).forEach(file -> elements(file.getElementsByTagName(findingElement)).forEach(finding ->
                rulesByFixture.get(relativeName(fixtureRoot, realPath(Path.of(file.getAttribute("name")))))
                        .add(ruleName.apply(finding.getAttribute(ruleAttribute)))));
        return rulesByFixture;
    }

    private static Element parse(Path report) {
        try {
            return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(report.toFile()).getDocumentElement();
        } catch (Exception e) {
            throw new IllegalStateException("cannot read " + report, e);
        }
    }

    private static Stream<Element> elements(NodeList nodes) {
        return IntStream.range(0, nodes.getLength()).mapToObj(index -> (Element) nodes.item(index));
    }

    private static String relativeName(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    private static Path realPath(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
