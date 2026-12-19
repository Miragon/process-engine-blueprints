package io.miragon.common.architecture.fixture.violation.transactions.application.service;

import jakarta.transaction.Transactional;

/** Breaks transactional classes roll back on every exception, with Jakarta's annotation. */
@Transactional(dontRollbackOn = IllegalStateException.class)
public class DontRollbackOnService {

    public void book() {
        // the annotation is the violation
    }
}
