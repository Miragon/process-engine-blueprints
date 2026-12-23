package io.miragon.common.architecture.fixture.violation.hexagon.config;

import java.util.List;

/** Breaks the layers: a top-level config package belongs to no layer. */
public record CorsSettings(List<String> allowedOrigins) {
}
