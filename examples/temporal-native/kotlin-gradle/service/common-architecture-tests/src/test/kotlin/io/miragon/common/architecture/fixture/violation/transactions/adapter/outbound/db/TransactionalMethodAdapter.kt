package io.miragon.common.architecture.fixture.violation.transactions.adapter.outbound.db

import jakarta.transaction.Transactional

/** Breaks only methods of application services are transactional. */
class TransactionalMethodAdapter {
    @Transactional
    fun save() = Unit
}
