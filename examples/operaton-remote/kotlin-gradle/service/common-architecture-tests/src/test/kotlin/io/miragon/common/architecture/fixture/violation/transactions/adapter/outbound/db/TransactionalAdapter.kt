package io.miragon.common.architecture.fixture.violation.transactions.adapter.outbound.db

import org.springframework.transaction.annotation.Transactional

/** Breaks only application services are transactional. */
@Transactional
class TransactionalAdapter {
    fun save() = Unit
}
