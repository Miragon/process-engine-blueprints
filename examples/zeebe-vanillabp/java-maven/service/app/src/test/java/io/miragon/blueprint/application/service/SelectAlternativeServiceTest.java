package io.miragon.blueprint.application.service;

import static io.miragon.blueprint.domain.leasing.TestObjectBuilder.testLeasingApplication;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.miragon.blueprint.application.port.inbound.SelectAlternativeUseCase;
import io.miragon.blueprint.application.port.outbound.BikePortfolioRepository;
import io.miragon.blueprint.application.port.outbound.LeasingApplicationRepository;
import io.miragon.blueprint.application.port.outbound.LeasingProcess;
import io.miragon.blueprint.domain.bike.Bike;
import io.miragon.blueprint.domain.bike.BikeId;
import io.miragon.blueprint.domain.leasing.ApplicationId;
import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.LeasingApplication;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SelectAlternativeServiceTest {

    private final LeasingApplicationRepository repository = mock(LeasingApplicationRepository.class);
    private final BikePortfolioRepository bikePortfolio = mock(BikePortfolioRepository.class);
    private final LeasingProcess process = mock(LeasingProcess.class);
    private final SelectAlternativeService underTest =
            new SelectAlternativeService(repository, bikePortfolio, process);

    @Test
    void anAcceptedAlternativeFromTheCataloguePointsTheApplicationAtItAndCompletesTheTask() {

        // given: an application whose requested bike was unavailable, and an alternative of the catalogue
        LeasingApplication application = testLeasingApplication().build();
        when(repository.findById(application.id())).thenReturn(Optional.of(application));
        when(bikePortfolio.findByBikeId(new BikeId("BIKE-800")))
                .thenReturn(Optional.of(new Bike(new BikeId("BIKE-800"), "Carbon Road 800")));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        // when: the alternative bike is selected
        underTest.selectAlternative(new SelectAlternativeUseCase.Command(application.id(), true, new BikeId("BIKE-800")));

        // then: the alternative is looked up, not written; the application points at it and the task is completed
        verify(repository).findById(application.id());
        verify(bikePortfolio).findByBikeId(new BikeId("BIKE-800"));
        verify(repository).save(argThat(saved -> saved.bikeId().equals(new BikeId("BIKE-800"))));
        verify(process).completeAlternativeClarification(application.id(), true);
        verifyNoMoreInteractions(repository, bikePortfolio, process);
    }

    @Test
    void anAcceptedAlternativeThatIsNotInTheCatalogueIsRefusedWithoutCompletingTheTask() {

        // given: an application whose requested bike was unavailable, and a bike the catalogue does not know
        LeasingApplication application = testLeasingApplication().build();
        when(repository.findById(application.id())).thenReturn(Optional.of(application));
        when(bikePortfolio.findByBikeId(new BikeId("BIKE-UNKNOWN"))).thenReturn(Optional.empty());

        // when / then: the decision is refused; the application is not changed and the task stays open
        assertThatThrownBy(() -> underTest.selectAlternative(
                new SelectAlternativeUseCase.Command(application.id(), true, new BikeId("BIKE-UNKNOWN"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown bike BIKE-UNKNOWN");
        verify(repository).findById(application.id());
        verify(bikePortfolio).findByBikeId(new BikeId("BIKE-UNKNOWN"));
        verifyNoMoreInteractions(repository, bikePortfolio, process);
    }

    @Test
    void noAlternativeCompletesTheUserTaskWithoutTouchingTheBike() {

        // given: an application whose requested bike was unavailable
        LeasingApplication application = testLeasingApplication().build();
        when(repository.findById(application.id())).thenReturn(Optional.of(application));

        // when: no alternative is found
        underTest.selectAlternative(new SelectAlternativeUseCase.Command(application.id(), false, null));

        // then: neither the portfolio nor the application is touched, and the task is completed as declined
        verify(repository).findById(application.id());
        verify(process).completeAlternativeClarification(application.id(), false);
        verifyNoMoreInteractions(repository, bikePortfolio, process);
    }

    @Test
    void anUnknownApplicationIsRefusedByNameBeforeThePortfolioOrTheProcessIsTouched() {

        // given: an application the repository does not know
        ApplicationId id = ApplicationId.of("123e4567-e89b-12d3-a456-426614174000");
        when(repository.findById(id)).thenReturn(Optional.empty());
        SelectAlternativeUseCase.Command command =
                new SelectAlternativeUseCase.Command(id, true, new BikeId("BIKE-800"));

        // when / then: the selection is refused and the message names the application
        assertThatThrownBy(() -> underTest.selectAlternative(command))
                .isInstanceOf(ApplicationNotFoundException.class)
                .hasMessage("Unknown application " + id);
        verify(repository).findById(id);
        verifyNoMoreInteractions(repository, bikePortfolio, process);
    }
}
