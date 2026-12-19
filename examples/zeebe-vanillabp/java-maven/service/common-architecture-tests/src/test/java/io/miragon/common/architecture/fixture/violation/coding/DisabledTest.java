package io.miragon.common.architecture.fixture.violation.coding;

import org.junit.jupiter.api.Disabled;

/** Breaks tests are not disabled. Without @Test, JUnit does not run it. */
public class DisabledTest {

    @Disabled
    public void skipped() {
        // the annotation is the violation
    }
}
