package io.miragon.blueprint.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.application.port.inbound.SubmitLeasingRequestUseCase;
import io.miragon.blueprint.application.port.outbound.BikePortfolioRepository;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.bike.Bike;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.CustomerName;
import io.miragon.blueprint.domain.leasing.Email;
import io.miragon.blueprint.domain.leasing.LeasingStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SubmitLeasingRequestServiceTest {

    private final LeasingApplicationRepository repository = mock(LeasingApplicationRepository.class);
    private final BikePortfolioRepository bikePortfolio = mock(BikePortfolioRepository.class);
    private final LeasingProcess process = mock(LeasingProcess.class);
    private final Clock clock = Clock.fixed(Instant.parse("2024-01-15T10:30:00Z"), ZoneOffset.UTC);
    private final SubmitLeasingRequestService underTest =
            new SubmitLeasingRequestService(repository, bikePortfolio, process, clock);

    @Test
    void submitPersistsAReceivedApplicationForACatalogueBikeAndStartsTheProcess() {

        // given: a leasing-request command for a bike of the catalogue and stubbed out-ports
        SubmitLeasingRequestUseCase.Command command = commandFor(new BikeId("BIKE-900"), 3500.0);
        when(bikePortfolio.findByBikeId(new BikeId("BIKE-900")))
                .thenReturn(Optional.of(new Bike(new BikeId("BIKE-900"), "Gravel Explorer 900")));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        // when: the use case is invoked
        ApplicationId id = underTest.submit(command);

        // then: the bike is looked up, not written; a RECEIVED application referencing it is saved, and the process starts
        verify(bikePortfolio).findByBikeId(new BikeId("BIKE-900"));
        verify(repository).save(argThat(application ->
                application.id().equals(id)
                        && application.status() == LeasingStatus.RECEIVED
                        && application.bikeId().equals(new BikeId("BIKE-900"))
                        && application.createdAt().equals(LocalDateTime.now(clock))));
        verify(process).submitRequest(argThat(application -> application.id().equals(id)));
        verifyNoMoreInteractions(repository, bikePortfolio, process);
    }

    @Test
    void submitRefusesAnUnknownBikeBeforeAnythingIsPersistedOrStarted() {

        // given: a leasing-request command for a bike the catalogue does not know
        SubmitLeasingRequestUseCase.Command command = commandFor(new BikeId("BIKE-UNKNOWN"), 3500.0);
        when(bikePortfolio.findByBikeId(new BikeId("BIKE-UNKNOWN"))).thenReturn(Optional.empty());

        // when / then: the request is refused, and neither the application nor the process is touched
        assertThatThrownBy(() -> underTest.submit(command))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown bike BIKE-UNKNOWN");
        verify(bikePortfolio).findByBikeId(new BikeId("BIKE-UNKNOWN"));
        verifyNoMoreInteractions(repository, bikePortfolio, process);
    }

    @Test
    void submitRejectsARequestWithoutIncomeAndStartsNoProcess() {

        // given: a leasing-request command without any income
        SubmitLeasingRequestUseCase.Command command = commandFor(new BikeId("BIKE-900"), 0.0);
        when(bikePortfolio.findByBikeId(new BikeId("BIKE-900")))
                .thenReturn(Optional.of(new Bike(new BikeId("BIKE-900"), "Gravel Explorer 900")));

        // when / then: the request is refused before anything is persisted or started
        assertThatThrownBy(() -> underTest.submit(command)).isInstanceOf(IllegalArgumentException.class);
        verify(repository, never()).save(any());
        verify(process, never()).submitRequest(any());
    }

    private static SubmitLeasingRequestUseCase.Command commandFor(BikeId bikeId, double monthlyNetIncome) {
        return new SubmitLeasingRequestUseCase.Command(
                new CustomerName("John Doe"),
                new Email("john.doe@test.com"),
                35,
                monthlyNetIncome,
                bikeId);
    }
}
