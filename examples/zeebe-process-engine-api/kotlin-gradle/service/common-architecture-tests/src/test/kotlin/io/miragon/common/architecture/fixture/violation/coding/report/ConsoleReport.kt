package io.miragon.common.architecture.fixture.violation.coding.report

/** Breaks no println: diagnostics go through a logger. */
class ConsoleReport {
    fun print(message: String) = System.out.println(message)
}
