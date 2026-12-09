package io.miragon.blueprint.adapter.outbound.insurance

import io.miragon.blueprint.application.port.outbound.InsurancePort
import io.miragon.blueprint.domain.leasing.ApplicationId
import mu.KotlinLogging
import org.springframework.stereotype.Component

/**
 * Blueprint insurance adapter — logs instead of calling a real insurer. Swap this for a real
 * integration (bind / revoke a policy) without touching the application layer.
 */
@Component
class LoggingInsuranceAdapter : InsurancePort {

    private val log = KotlinLogging.logger {}

    override fun issuePolicy(id: ApplicationId) {
        log.info { "Issuing insurance policy for application ${id.value}" }
    }

    override fun cancelPolicy(id: ApplicationId) {
        log.info { "Cancelling insurance policy for application ${id.value}" }
    }
}
