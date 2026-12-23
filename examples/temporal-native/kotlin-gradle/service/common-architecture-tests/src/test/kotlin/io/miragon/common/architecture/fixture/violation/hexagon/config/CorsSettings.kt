package io.miragon.common.architecture.fixture.violation.hexagon.config

/** Breaks the layers: a top-level config package belongs to no layer. */
class CorsSettings(
    val allowedOrigins: List<String>,
)
