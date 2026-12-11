package io.miragon.blueprint.adapter.process;

import com.tngtech.jgiven.annotation.Description;
import dev.bpmcrafters.processengineapi.testing.jgiven.AssertStage;
import io.miragon.bpmn.runtime.FlowNode;
import io.miragon.bpmn.runtime.path.PathWalk;
import java.util.Arrays;

/** Path assertions on the compile-checked {@link PathWalk} of the generated process API. */
public class LeasingAssertions extends AssertStage<LeasingAssertions> {

    /** Every node of {@code path} in walk order. Only meaningful within one sequential branch: walk parallel branches as separate paths. */
    @Description("the process has passed $path in order")
    public LeasingAssertions processHasPassedInOrder(PathWalk.Trail path) {
        return processHasPassedInOrder(path.getIds());
    }

    /** A path that does not end in an end event, walked in order. */
    @Description("the process has passed $path in order")
    public LeasingAssertions processHasPassedInOrder(PathWalk<?, ?> path) {
        return processHasPassedInOrder(path.getIds());
    }

    /** Every node of {@code path} in any order, where the engine does not guarantee one, e.g. compensation handlers. */
    @Description("the process has passed $path")
    public LeasingAssertions processHasPassed(PathWalk.Trail path) {
        return processHasPassed(path.getDistinctIds());
    }

    @Description("the process has not passed $nodes")
    public LeasingAssertions processHasNotPassed(FlowNode... nodes) {
        return processHasNotPassed(Arrays.stream(nodes).map(node -> node.getId().getValue()).toArray(String[]::new));
    }
}
