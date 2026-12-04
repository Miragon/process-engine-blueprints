package io.miragon.blueprint.domain.leasing

/** Raised when no leasing application is stored under the id. The REST adapter answers 404. */
class ApplicationNotFoundException(
    id: ApplicationId,
) : RuntimeException("Unknown application $id")
