package io.miragon.common.architecture.fixture.violation.transactions.application.service

import org.springframework.transaction.annotation.Transactional

/** Breaks transactional methods roll back on every exception. */
class NoRollbackMethodService {
    @Transactional(noRollbackFor = [IllegalStateException::class])
    fun book() = Unit
}
