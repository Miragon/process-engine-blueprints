package io.miragon.blueprint.adapter.outbound.engine

import org.springframework.web.client.RestClientResponseException

/**
 * Translates the remote engine's 4xx into what the rest of the service understands, so the REST adapter
 * needs no type of the HTTP client: a 4xx (typically a correlation that finds the process token no longer at
 * the expected wait state, e.g. a withdraw arriving too late) becomes a [NoSuchElementException]. Any other
 * engine error passes on untranslated and answers 500, as in the Zeebe examples.
 */
internal object EngineErrorMapper {

    fun <T> translatingErrors(engineCall: () -> T): T =
        try {
            engineCall()
        } catch (exception: RestClientResponseException) {
            if (exception.statusCode.is4xxClientError) {
                throw NoSuchElementException(exception.message, exception)
            }
            throw exception
        }
}
