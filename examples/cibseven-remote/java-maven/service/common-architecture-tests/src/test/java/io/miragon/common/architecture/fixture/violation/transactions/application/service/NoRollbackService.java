package io.miragon.common.architecture.fixture.violation.transactions.application.service;

import org.springframework.transaction.annotation.Transactional;

/** Breaks transactional classes roll back on every exception. */
@Transactional(noRollbackFor = IllegalStateException.class)
public class NoRollbackService {

    public void book() {
        // the annotation is the violation
    }
}
