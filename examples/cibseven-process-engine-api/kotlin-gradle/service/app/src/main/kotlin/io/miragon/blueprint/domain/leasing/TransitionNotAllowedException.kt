package io.miragon.blueprint.domain.leasing

/**
 * Raised when an application is asked to move to a status its current status does not lead to, such as
 * withdrawing an active leasing, or to take a step its status does not allow, such as signing a contract that
 * was not issued. The REST adapter answers 409, and no message reaches the engine.
 */
class TransitionNotAllowedException(message: String) : RuntimeException(message) {

    constructor(id: ApplicationId, from: LeasingStatus, to: LeasingStatus) :
        this("Application $id cannot move from $from to $to")
}
