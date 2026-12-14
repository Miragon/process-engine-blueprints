package io.miragon.blueprint.adapter.outbound.db;

import io.miragon.blueprint.application.port.outbound.BikePortfolioRepository;
import io.miragon.blueprint.domain.bike.Bike;
import io.miragon.blueprint.domain.bike.BikeId;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Seeds MiraVelo's bike catalogue on start-up so the picker ({@code GET /api/bikes}) is never empty
 * and the Bruno scenarios always find their ids. Idempotent — {@code save} upserts by id.
 *
 * <p>{@code BIKE-OOS} is seeded deliberately: it is the dealer's out-of-stock bike, so selecting it
 * drives the bike-unavailable → alternative-selection scenario end to end. {@code BIKE-FAIL} and
 * {@code BIKE-CUSTOM} are seeded for the same reason: ordering {@code BIKE-FAIL} makes the simulated
 * dealer fail (the incident demo), and the dealer refuses to cancel the order of the custom build
 * {@code BIKE-CUSTOM} (the clarify-return branch of a withdrawal). A request may only reference a bike
 * of this catalogue. Availability itself is decided by the dealer, not stored here.
 *
 * <p>It belongs to the db adapter: it only fills the store behind {@link BikePortfolioRepository} with
 * reference data and drives no use case.
 */
@Component
public class BikeCatalogueSeedingAdapter implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BikeCatalogueSeedingAdapter.class);

    private static final List<Bike> CATALOGUE = List.of(
            new Bike(new BikeId("BIKE-900"), "Gravel Explorer 900"),
            new Bike(new BikeId("BIKE-800"), "Carbon Road 800"),
            new Bike(new BikeId("BIKE-OOS"), "Mountain Trail 600"),
            new Bike(new BikeId("BIKE-FAIL"), "Urban Commuter 400"),
            new Bike(new BikeId("BIKE-CUSTOM"), "Touring Classic 500"));

    private final BikePortfolioRepository bikePortfolio;

    public BikeCatalogueSeedingAdapter(BikePortfolioRepository bikePortfolio) {
        this.bikePortfolio = bikePortfolio;
    }

    @Override
    public void run(ApplicationArguments args) {
        CATALOGUE.forEach(bikePortfolio::save);
        log.info("Seeded {} bikes into the portfolio", CATALOGUE.size());
    }
}
