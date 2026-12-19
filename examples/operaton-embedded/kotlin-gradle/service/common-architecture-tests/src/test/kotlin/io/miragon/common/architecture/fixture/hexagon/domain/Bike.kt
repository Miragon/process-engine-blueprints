package io.miragon.common.architecture.fixture.hexagon.domain

import java.time.Instant

data class Bike(
    val id: String,
    val availableFrom: Instant,
)
