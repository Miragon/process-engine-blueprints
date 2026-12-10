package io.miragon.common.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

/**
 * Konsist half of the combined suite: the *source-structure* rules that ArchUnit cannot see, because
 * the Kotlin compiler erases them into synthetic bytecode.
 *
 * Only the files bpmn-to-code generates are excluded, recognised by `@GeneratedByBpmnToCode` on their
 * top-level type — they are machine-written from the BPMN models and fixed in the generator, not by
 * hand. Handwritten code next to them in `adapter.process` is checked like any other.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class KotlinSourceGuidelinesTest(
    val pathFromRoot: String,
) {

    @Test
    fun `no wildcard imports`() {
        Konsist
            .scopeFromProject()
            .files
            .filterNot { it.isGeneratedByBpmnToCode() }
            .flatMap { it.imports }
            .assertFalse(additionalMessage = "import each type by name; only java.util may use a wildcard") {
                it.isWildcard && !it.name.startsWith("java.util")
            }
    }

    /**
     * ArchUnit reads bytecode, where the Kotlin compiler merges every top-level declaration of a
     * `.kt` file into synthetic class files — so it cannot tell how many declarations a source file
     * holds. Konsist reads the source directly and can. This rule is the reason both tools earn their
     * place in the combined suite.
     */
    @Test
    fun `files define at most one top-level class, interface or object`() {
        Konsist
            .scopeFromPackage("$pathFromRoot..")
            .files
            .filterNot { it.isGeneratedByBpmnToCode() }
            .assertTrue(additionalMessage = "move every further top-level class, interface or object into a file of its own") { file ->
                file.classesAndInterfacesAndObjects(includeNested = false, includeLocal = false).size <= 1
            }
    }

    private fun KoFileDeclaration.isGeneratedByBpmnToCode() =
        classesAndInterfacesAndObjects(includeNested = false).any { it.hasAnnotationWithName(GENERATED_BY_BPMN_TO_CODE) }

    private companion object {
        /** bpmn-to-code annotates every top-level type it generates with it: each process API and each shared definition. */
        const val GENERATED_BY_BPMN_TO_CODE = "io.miragon.bpmn.runtime.GeneratedByBpmnToCode"
    }
}
