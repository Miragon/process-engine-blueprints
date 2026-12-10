package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.ReportHandoverUseCase;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ReportHandoverService implements ReportHandoverUseCase {

    private final LeasingProcess process;
    private final LeasingApplicationRepository repository;

    public ReportHandoverService(LeasingProcess process, LeasingApplicationRepository repository) {
        this.process = process;
        this.repository = repository;
    }

    /**
     * Looks the application up and moves it to HANDED_OVER first, so an unknown id or a bike that is not
     * ordered fails before the engine is asked.
     */
    @Override
    public void reportHandover(ApplicationId id) {
        LeasingApplication application = repository.findById(id)
                .orElseThrow(() -> new ApplicationNotFoundException(id));
        LeasingApplication handedOverApplication = application.reportHandover();
        process.correlateHandoverReported(id);
        repository.save(handedOverApplication);
    }
}
