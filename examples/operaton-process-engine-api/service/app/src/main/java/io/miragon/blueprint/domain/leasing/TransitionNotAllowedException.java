package io.miragon.blueprint.domain.leasing;

/**
 * Raised when an application is asked to move to a status its current status does not lead to, such as
 * withdrawing an active leasing. The REST adapter answers 409, and no message reaches the engine.
 */
public class TransitionNotAllowedException extends RuntimeException {

    public TransitionNotAllowedException(ApplicationId id, LeasingStatus from, LeasingStatus to) {
        super("Application " + id + " cannot move from " + from + " to " + to);
    }
}
