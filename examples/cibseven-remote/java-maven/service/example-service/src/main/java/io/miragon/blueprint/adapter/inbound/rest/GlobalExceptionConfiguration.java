package io.miragon.blueprint.adapter.inbound.rest;

import io.miragon.blueprint.domain.leasing.ApplicationNotFoundException;
import io.miragon.blueprint.domain.leasing.TransitionNotAllowedException;
import java.net.URI;
import java.util.NoSuchElementException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Cross-cutting web error handling for the REST adapter: turns domain and input errors into RFC 9457
 * {@code application/problem+json} responses (Spring serialises {@link ProblemDetail} as such
 * automatically).
 *
 * <p>This is web configuration, hence the {@code Configuration} suffix whitelisted for
 * {@code adapter.inbound.rest} and its home here rather than in a new top-level {@code config} package
 * (which the architecture tests would reject).
 */
@RestControllerAdvice
public class GlobalExceptionConfiguration {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionConfiguration.class);

    /** Invalid input — a bad UUID, a blank value object, an unknown status filter. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegalArgument(IllegalArgumentException exception) {
        log.debug("Bad request: {}", exception.getMessage());
        return problem(HttpStatus.BAD_REQUEST, "Invalid request", exception.getMessage());
    }

    /** Unknown aggregate — no leasing application is stored under the id. */
    @ExceptionHandler(ApplicationNotFoundException.class)
    public ProblemDetail handleApplicationNotFound(ApplicationNotFoundException exception) {
        log.debug("Not found: {}", exception.getMessage());
        return problem(HttpStatus.NOT_FOUND, "Resource not found", exception.getMessage());
    }

    /** Any other illegal state still answers 404 until it gets its own exception. */
    @ExceptionHandler(IllegalStateException.class)
    public ProblemDetail handleIllegalState(IllegalStateException exception) {
        log.debug("Unprocessable: {}", exception.getMessage());
        return problem(HttpStatus.NOT_FOUND, "Resource not found", exception.getMessage());
    }

    /**
     * Action not available — an action was requested while the process token is no longer at the
     * expected wait state (e.g. a withdraw arriving too late). The engine adapter reports the engine's 4xx
     * as {@link NoSuchElementException}, so no type of its HTTP client reaches this adapter.
     */
    @ExceptionHandler(NoSuchElementException.class)
    public ProblemDetail handleNoSuchElement(NoSuchElementException exception) {
        log.debug("Action not available: {}", exception.getMessage());
        return problem(HttpStatus.CONFLICT, "Action not available in the current state", exception.getMessage());
    }

    /** Action not allowed — the application's status does not lead to the requested one. */
    @ExceptionHandler(TransitionNotAllowedException.class)
    public ProblemDetail handleTransitionNotAllowed(TransitionNotAllowedException exception) {
        log.debug("Action not allowed: {}", exception.getMessage());
        return problem(HttpStatus.CONFLICT, "Action not available in the current state", exception.getMessage());
    }

    private ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problemDetail = ProblemDetail.forStatus(status);
        problemDetail.setTitle(title);
        problemDetail.setDetail(detail);
        problemDetail.setType(URI.create("https://miravelo.example/problems/" + status.value()));
        return problemDetail;
    }
}
