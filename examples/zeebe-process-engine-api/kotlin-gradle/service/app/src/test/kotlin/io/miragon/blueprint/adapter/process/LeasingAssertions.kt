package io.miragon.blueprint.adapter.process

import com.tngtech.jgiven.annotation.Description
import dev.bpmcrafters.processengineapi.testing.jgiven.AssertStage
import io.miragon.bpmn.runtime.FlowNode
import io.miragon.bpmn.runtime.path.ProcessPath

/** Path assertions on the compile-checked [ProcessPath] of the generated process API. */
open class LeasingAssertions : AssertStage<LeasingAssertions>() {

    /** Every node of [path] in walk order. Only meaningful within one sequential branch: walk parallel branches as separate paths. */
    @Description("the process has passed \$path in order")
    open fun processHasPassedInOrder(path: ProcessPath<*>): LeasingAssertions = processHasPassedInOrder(*path.ids)

    /** Every node of [path] in any order, where the engine does not guarantee one, e.g. compensation handlers. */
    @Description("the process has passed \$path")
    open fun processHasPassed(path: ProcessPath<*>): LeasingAssertions = processHasPassed(*path.distinctIds)

    @Description("the process has not passed \$nodes")
    open fun processHasNotPassed(vararg nodes: FlowNode): LeasingAssertions =
        processHasNotPassed(*nodes.map { it.id.value }.toTypedArray())
}
