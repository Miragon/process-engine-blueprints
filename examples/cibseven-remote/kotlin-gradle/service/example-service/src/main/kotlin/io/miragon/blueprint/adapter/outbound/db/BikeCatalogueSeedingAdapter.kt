package io.miragon.blueprint.adapter.outbound.db

import io.miragon.blueprint.application.port.outbound.BikePortfolioRepository
import io.miragon.blueprint.domain.bike.Bike
import io.miragon.blueprint.domain.bike.BikeId
import mu.KotlinLogging
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.stereotype.Component

/**
 * Seeds MiraVelo's bike catalogue on start-up so the submit form's picker is never empty and the
 * Bruno / Playwright scenarios always find their ids. Idempotent — `save` upserts by id.
 *
 * `BIKE-OOS` is seeded deliberately: it is the dealer's out-of-stock bike, so selecting it from the
 * UI drives the bike-unavailable → alternative-selection scenario end to end. `BIKE-FAIL` and
 * `BIKE-CUSTOM` are seeded for the same reason: ordering `BIKE-FAIL` makes the simulated dealer fail
 * (the incident demo), and the dealer refuses to cancel the order of the custom build `BIKE-CUSTOM`
 * (the clarify-return branch of a withdrawal). A request may only reference a bike of this catalogue.
 * Availability itself is decided by the dealer, not stored here.
 *
 * It belongs to the db adapter: it only fills the store behind [BikePortfolioRepository] with reference
 * data and drives no use case.
 */
@Component
class BikeCatalogueSeedingAdapter(
    private val bikePortfolio: BikePortfolioRepository,
) : ApplicationRunner {

    private val log = KotlinLogging.logger {}

    override fun run(args: ApplicationArguments) {
        CATALOGUE.forEach { bikePortfolio.save(it) }
        log.info { "Seeded ${CATALOGUE.size} bikes into the portfolio" }
    }

    private companion object {
        val CATALOGUE =
            listOf(
                Bike(BikeId("BIKE-900"), "Gravel Explorer 900"),
                Bike(BikeId("BIKE-800"), "Carbon Road 800"),
                Bike(BikeId("BIKE-OOS"), "Mountain Trail 600"),
                Bike(BikeId("BIKE-FAIL"), "Urban Commuter 400"),
                Bike(BikeId("BIKE-CUSTOM"), "Touring Classic 500"),
            )
    }
}
