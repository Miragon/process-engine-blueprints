package io.miragon.blueprint.adapter.outbound.engine;

import java.util.NoSuchElementException;
import java.util.function.Supplier;
import org.springframework.web.client.RestClientResponseException;

/**
 * Translates the remote engine's 4xx into what the rest of the service understands, so the REST adapter
 * needs no type of the HTTP client: a 4xx (typically a correlation that finds the process token no longer at
 * the expected wait state, e.g. a withdraw arriving too late) becomes a {@link NoSuchElementException}. Any
 * other engine error passes on untranslated and answers 500, as in the Zeebe examples.
 */
final class EngineErrorMapper {

    private EngineErrorMapper() {
    }

    static <T> T translatingErrors(Supplier<T> engineCall) {
        try {
            return engineCall.get();
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().is4xxClientError()) {
                throw new NoSuchElementException(exception.getMessage(), exception);
            }
            throw exception;
        }
    }
}
