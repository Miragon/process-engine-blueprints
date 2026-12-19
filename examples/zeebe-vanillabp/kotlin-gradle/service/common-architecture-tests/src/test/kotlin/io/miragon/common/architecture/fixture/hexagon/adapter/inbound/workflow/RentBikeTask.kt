package io.miragon.common.architecture.fixture.hexagon.adapter.inbound.workflow

import io.miragon.common.architecture.fixture.engine.EngineExecution
import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase

/** An engine adapter may use the engine's types. */
class RentBikeTask(
    private val rentBikeUseCase: RentBikeUseCase,
) {
    fun execute(execution: EngineExecution) = rentBikeUseCase.rent(execution.businessKey)
}
