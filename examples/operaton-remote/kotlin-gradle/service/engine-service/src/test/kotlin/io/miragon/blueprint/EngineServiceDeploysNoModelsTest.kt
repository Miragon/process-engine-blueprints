package io.miragon.blueprint

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.operaton.bpm.spring.boot.starter.property.OperatonBpmProperties
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.ConfigurationPropertySources
import org.springframework.boot.env.YamlPropertySourceLoader
import org.springframework.core.io.ClassPathResource
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isRegularFile

/**
 * Guards that this engine host stays model-agnostic: the service that owns a process owns its BPMN/DMN models and deploys
 * them over REST at start-up (`ProcessModelDeploymentAdapter`). A model shipped here, or the engine's classpath
 * auto-deployment switched back on, would deploy a model past its owner. Plain JUnit, no engine started.
 */
class EngineServiceDeploysNoModelsTest {

    @Test
    fun `ships no bpmn or dmn models because the services that own the processes deploy them`() {
        val models = Files.walk(MAIN_RESOURCES).use { paths ->
            paths.filter { it.isRegularFile() }
                .map { MAIN_RESOURCES.relativize(it).toString() }
                .filter { name -> MODEL_EXTENSIONS.any { name.endsWith(it) } }
                .toList()
        }

        assertThat(models)
            .withFailMessage(
                "The engine ships the process models %s. Move each one to the service that owns its process: " +
                    "that service deploys its models at start-up.",
                models,
            )
            .isEmpty()
    }

    @Test
    fun `keeps the classpath auto-deployment off because the services that own the processes deploy them`() {
        val applicationYaml = YamlPropertySourceLoader().load("application.yaml", ClassPathResource("application.yaml"))
        val engineProperties = Binder(ConfigurationPropertySources.from(applicationYaml))
            .bindOrCreate(OperatonBpmProperties.PREFIX, OperatonBpmProperties::class.java)

        assertThat(engineProperties.deploymentResourcePattern)
            .withFailMessage(
                "%s.deployment-resource-pattern is %s, so the engine deploys models from its own classpath. " +
                    "Set it to []: each service deploys the models of the processes it owns at start-up.",
                OperatonBpmProperties.PREFIX,
                engineProperties.deploymentResourcePattern.contentToString(),
            )
            .isEmpty()
    }

    private companion object {
        val MAIN_RESOURCES: Path = Path.of("src/main/resources")
        val MODEL_EXTENSIONS = listOf(".bpmn", ".dmn")
    }
}
