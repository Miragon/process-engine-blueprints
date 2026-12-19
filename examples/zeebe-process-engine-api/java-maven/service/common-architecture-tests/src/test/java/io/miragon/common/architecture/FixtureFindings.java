package io.miragon.common.architecture;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * What the static-analysis fixtures expect and what a tool reported on them. A fixture marks each finding it expects
 * with {@code // expect: <rule>[, <rule>]} on the line before, or with {@code // expect in file: <rule>} for a check on
 * the whole file. Every other line must stay clean.
 */
final class FixtureFindings {

    private static final Pattern MARKER = Pattern.compile("// expect( in file)?: (.+)$");

    private FixtureFindings() {
    }

    /** A finding of one rule; {@code line} is {@code null} for a check on the whole file. */
    record Finding(String fixture, Integer line, String rule) {
    }

    static Set<Finding> expected(Path fixtures) {
        Path root = realPath(fixtures);
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile)
                    .flatMap(file -> markersIn(relativeName(root, file), readLines(file)))
                    .collect(Collectors.toSet());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Stream<Finding> markersIn(String fixture, List<String> lines) {
        return IntStream.range(0, lines.size()).boxed().flatMap(index -> {
            Matcher marker = MARKER.matcher(lines.get(index));
            if (!marker.find()) {
                return Stream.empty();
            }
            Integer line = marker.group(1) == null ? index + 2 : null;
            return Arrays.stream(marker.group(2).split(",")).map(rule -> new Finding(fixture, line, rule.strip()));
        });
    }

    /**
     * The findings of a tool's XML report: each {@code findingElement} below a {@code file} element, at its
     * {@code lineAttribute}, named by {@code ruleName} from its {@code ruleAttribute}. A finding of a check the fixture
     * expects on the whole file loses its line.
     */
    static Set<Finding> reported(Path report, Path fixtures, String findingElement, String lineAttribute,
            String ruleAttribute, UnaryOperator<String> ruleName) {
        Path root = realPath(fixtures);
        Set<Finding> expected = expected(fixtures);
        Set<Finding> reported = new HashSet<>();
        elements(parse(report).getElementsByTagName("file")).forEach(file -> {
            String fixture = relativeName(root, realPath(Path.of(file.getAttribute("name"))));
            elements(file.getElementsByTagName(findingElement)).forEach(finding -> {
                String rule = ruleName.apply(finding.getAttribute(ruleAttribute));
                boolean wholeFile = expected.contains(new Finding(fixture, null, rule));
                Integer line = wholeFile ? null : Integer.valueOf(finding.getAttribute(lineAttribute));
                reported.add(new Finding(fixture, line, rule));
            });
        });
        return reported;
    }

    private static List<String> readLines(Path file) {
        try {
            return Files.readAllLines(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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
