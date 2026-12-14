package io.miragon.blueprint.domain.leasing;

import java.io.Serial;

/**
 * Raised when an application is asked to move to a status its current status does not lead to, such as
 * withdrawing an active leasing, or to take a step its status does not allow, such as signing a contract that
 * was not issued. The REST adapter answers 409, and no message reaches the engine.
 */
public class TransitionNotAllowedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TransitionNotAllowedException(String message) {
        super(message);
    }

    public TransitionNotAllowedException(ApplicationId id, LeasingStatus from, LeasingStatus to) {
        super("Application " + id + " cannot move from " + from + " to " + to);
    }
}
