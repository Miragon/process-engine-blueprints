package io.miragon.common.architecture.fixture.violation.engine.application.service;

import io.miragon.common.architecture.fixture.engine.EngineExecution;

/** Breaks engine types stay in the engine adapters. */
public class EngineAwareService {

    public String businessKeyOf(EngineExecution execution) {
        return execution.businessKey();
    }
}
