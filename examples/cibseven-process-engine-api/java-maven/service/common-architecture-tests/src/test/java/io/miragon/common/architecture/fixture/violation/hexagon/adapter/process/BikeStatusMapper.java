package io.miragon.common.architecture.fixture.violation.hexagon.adapter.process;

import java.util.Map;

/** Breaks adapter.process holds only generated code and the engine configuration: this one is hand-written. */
public record BikeStatusMapper(Map<String, String> statuses) {
}
