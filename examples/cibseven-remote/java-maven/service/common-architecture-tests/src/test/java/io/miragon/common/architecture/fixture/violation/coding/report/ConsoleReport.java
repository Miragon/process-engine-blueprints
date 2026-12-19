package io.miragon.common.architecture.fixture.violation.coding.report;

/** Breaks no println: diagnostics go through a logger. */
public class ConsoleReport {

    public void print(String message) {
        System.out.println(message);
    }
}
