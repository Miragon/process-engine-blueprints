package io.miragon.blueprint;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.operaton.bpm.spring.boot.starter.property.OperatonBpmProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/**
 * Guards that this engine host stays model-agnostic: the service that owns a process owns its BPMN/DMN models and deploys
 * them over REST at start-up ({@code ProcessModelDeploymentAdapter}). A model shipped here, or the engine's
 * classpath auto-deployment switched back on, would deploy a model past its owner. Plain JUnit, no engine started.
 */
class EngineServiceDeploysNoModelsTest {

    private static final Path MAIN_RESOURCES = Path.of("src/main/resources");
    private static final List<String> MODEL_EXTENSIONS = List.of(".bpmn", ".dmn");

    @Test
    @DisplayName("ships no bpmn or dmn models because the services that own the processes deploy them")
    void shipsNoBpmnOrDmnModelsBecauseTheExampleServiceOwnsAndDeploysThem() throws IOException {
        List<String> models;
        try (Stream<Path> paths = Files.walk(MAIN_RESOURCES)) {
            models = paths.filter(Files::isRegularFile)
                    .map(path -> MAIN_RESOURCES.relativize(path).toString())
                    .filter(name -> MODEL_EXTENSIONS.stream().anyMatch(name::endsWith))
                    .toList();
        }

        assertThat(models)
                .withFailMessage(
                        "The engine ships the process models %s. Move each one to the service that owns its process: "
                                + "that service deploys its models at start-up.",
                        models)
                .isEmpty();
    }

    @Test
    @DisplayName("keeps the classpath auto-deployment off because the services that own the processes deploy them")
    void keepsTheClasspathAutoDeploymentOffBecauseTheExampleServiceDeploysTheModels() throws IOException {
        List<PropertySource<?>> applicationYaml =
                new YamlPropertySourceLoader().load("application.yaml", new ClassPathResource("application.yaml"));
        OperatonBpmProperties engineProperties = new Binder(ConfigurationPropertySources.from(applicationYaml))
                .bindOrCreate(OperatonBpmProperties.PREFIX, OperatonBpmProperties.class);

        assertThat(engineProperties.getDeploymentResourcePattern())
                .withFailMessage(
                        "%s.deployment-resource-pattern is %s, so the engine deploys models from its own classpath. "
                                + "Set it to []: each service deploys the models of the processes it owns at start-up.",
                        OperatonBpmProperties.PREFIX,
                        Arrays.toString(engineProperties.getDeploymentResourcePattern()))
                .isEmpty();
    }
}
