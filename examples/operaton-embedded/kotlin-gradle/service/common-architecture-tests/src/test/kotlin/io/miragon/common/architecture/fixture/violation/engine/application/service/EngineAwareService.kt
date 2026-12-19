package io.miragon.common.architecture.fixture.violation.engine.application.service

import io.miragon.common.architecture.fixture.engine.EngineExecution

/** Breaks engine types stay in the engine adapters. */
class EngineAwareService {
    fun businessKeyOf(execution: EngineExecution) = execution.businessKey
}
