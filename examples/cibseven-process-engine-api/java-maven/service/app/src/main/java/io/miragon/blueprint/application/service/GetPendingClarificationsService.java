package io.miragon.blueprint.application.service;

import io.miragon.blueprint.application.port.inbound.GetPendingClarificationsQuery;
import io.miragon.blueprint.application.port.outbound.BikePortfolioRepository;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.TaskInboxPort;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import io.miragon.blueprint.domain.leasing.PendingClarification;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class GetPendingClarificationsService implements GetPendingClarificationsQuery {

    private static final Logger log = LoggerFactory.getLogger(GetPendingClarificationsService.class);

    private final TaskInboxPort taskInbox;
    private final LeasingApplicationRepository repository;
    private final BikePortfolioRepository bikePortfolio;

    public GetPendingClarificationsService(
            TaskInboxPort taskInbox,
            LeasingApplicationRepository repository,
            BikePortfolioRepository bikePortfolio) {
        this.taskInbox = taskInbox;
        this.repository = repository;
        this.bikePortfolio = bikePortfolio;
    }

    @Override
    public List<PendingClarification> pending() {
        List<TaskInboxPort.OpenClarification> openTasks = taskInbox.findOpenClarifications();
        // Pair each open task with its application. A task without one means the engine and the read model
        // disagree: log it and leave the task out of the list.
        List<Map.Entry<TaskInboxPort.OpenClarification, LeasingApplication>> cases = openTasks.stream()
                .flatMap(task -> {
                    Optional<LeasingApplication> application = repository.findById(task.applicationId());
                    if (application.isEmpty()) {
                        log.warn("Open clarification task for application {} has no leasing application; leaving it out of the list",
                                task.applicationId());
                    }
                    return application.map(found -> Map.entry(task, found)).stream();
                })
                .toList();
        Map<BikeId, String> models = new HashMap<>();
        bikePortfolio
                .findAllByIds(cases.stream().map(entry -> entry.getValue().bikeId()).toList())
                .forEach(bike -> models.put(bike.bikeId(), bike.model()));
        return cases.stream()
                .map(entry -> {
                    TaskInboxPort.OpenClarification task = entry.getKey();
                    LeasingApplication application = entry.getValue();
                    return new PendingClarification(
                            application.id(),
                            application.customerName(),
                            application.bikeId(),
                            models.get(application.bikeId()),
                            task.waitingSince());
                })
                .toList();
    }
}
