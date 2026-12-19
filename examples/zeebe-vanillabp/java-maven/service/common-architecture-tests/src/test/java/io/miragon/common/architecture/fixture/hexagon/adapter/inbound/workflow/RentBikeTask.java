package io.miragon.common.architecture.fixture.hexagon.adapter.inbound.workflow;

import io.miragon.common.architecture.fixture.engine.EngineExecution;
import io.miragon.common.architecture.fixture.hexagon.application.port.inbound.RentBikeUseCase;

/** An engine adapter may use the engine's types. */
public class RentBikeTask {

    private final RentBikeUseCase rentBikeUseCase;

    public RentBikeTask(RentBikeUseCase rentBikeUseCase) {
        this.rentBikeUseCase = rentBikeUseCase;
    }

    public RentBikeUseCase.Response execute(EngineExecution execution) {
        return rentBikeUseCase.rent(execution.businessKey());
    }
}
