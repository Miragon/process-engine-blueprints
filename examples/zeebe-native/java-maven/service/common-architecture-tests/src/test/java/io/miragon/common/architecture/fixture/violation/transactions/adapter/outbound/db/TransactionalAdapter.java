package io.miragon.common.architecture.fixture.violation.transactions.adapter.outbound.db;

import org.springframework.transaction.annotation.Transactional;

/** Breaks only application services are transactional. */
@Transactional
public class TransactionalAdapter {

    public void save() {
        // the annotation is the violation
    }
}
