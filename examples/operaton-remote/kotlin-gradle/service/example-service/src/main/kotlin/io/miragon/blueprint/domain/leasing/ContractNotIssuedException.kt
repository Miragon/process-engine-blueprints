package io.miragon.blueprint.domain.leasing

/**
 * Raised when a contract is to be revoked but none was issued for the application. The process only
 * cancels a contract it sent, so this points to a read model out of step with the process.
 */
class ContractNotIssuedException(
    id: ApplicationId,
) : RuntimeException("No contract issued for application $id")
