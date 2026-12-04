package io.miragon.blueprint.domain.leasing;

/** Raised when no leasing application is stored under the id. The REST adapter answers 404. */
public class ApplicationNotFoundException extends RuntimeException {

    public ApplicationNotFoundException(ApplicationId id) {
        super("Unknown application " + id);
    }
}
