package io.miragon.blueprint.domain.leasing;

import java.io.Serial;

/** Raised when no leasing application is stored under the id. The REST adapter answers 404. */
public class ApplicationNotFoundException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public ApplicationNotFoundException(ApplicationId id) {
        super("Unknown application " + id);
    }
}
