package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.SelectAlternativeUseCase;
import io.miragon.blueprint.application.port.outbound.BikePortfolioRepository;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SelectAlternativeService implements SelectAlternativeUseCase {

    private final LeasingApplicationRepository repository;
    private final BikePortfolioRepository bikePortfolio;
    private final LeasingProcess process;

    public SelectAlternativeService(
            LeasingApplicationRepository repository,
            BikePortfolioRepository bikePortfolio,
            LeasingProcess process) {
        this.repository = repository;
        this.bikePortfolio = bikePortfolio;
        this.process = process;
    }

    @Override
    public void selectAlternative(SelectAlternativeUseCase.Command command) {
        repository.findById(command.applicationId())
                .orElseThrow(() -> new ApplicationNotFoundException(command.applicationId()));
        BikeId alternativeBike = command.bikeId();
        if (command.alternativeFound() && bikePortfolio.findByBikeId(alternativeBike).isEmpty()) {
            throw new IllegalArgumentException("Unknown bike " + alternativeBike.value());
        }
        process.completeAlternativeClarification(
                command.applicationId(),
                command.alternativeFound(),
                command.bikeId());
    }
}
