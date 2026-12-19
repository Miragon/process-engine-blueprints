package io.miragon.common.architecture.fixture.violation.transactions.adapter.outbound.db;

import jakarta.transaction.Transactional;

/** Breaks only methods of application services are transactional. */
public class TransactionalMethodAdapter {

    @Transactional
    public void save() {
        // the annotation is the violation
    }
}
