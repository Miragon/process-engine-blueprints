package io.miragon.common.architecture

import org.junit.jupiter.api.Nested

/**
 * A single, ready-to-use architecture suite for a service — combining **ArchUnit** and **Konsist**,
 * each doing what it is best at.
 *
 * A service wires up the full suite with one line:
 *
 * ```kotlin
 * class ArchitectureTest : ServiceArchitectureTest("io.miragon.blueprint")
 * ```
 *
 * ### Why a mix, and who owns what
 *
 * - **ArchUnit** reads compiled **bytecode**, so it sees the fully resolved dependency graph. It owns
 *   the *dependency & structure* rules — hexagonal layering, technology-neutrality of domain &
 *   application, port/adapter isolation ([Dependencies]), naming conventions ([Naming]), freedom of
 *   cycles, the no-`println` check and no disabled tests ([CodingGuidelines]), and transactions only in the
 *   application services ([Transactions]).
 * - **Konsist** reads Kotlin **source**, so it sees things the compiler erases. It owns the
 *   *source-structure* rules — one top-level declaration per file (SRP) and no wildcard imports
 *   ([KotlinSource]).
 *
 * A service whose integration needs a transaction outside its application services names that package in
 * [transactionalPackages], next to `..application.service..`.
 *
 * This module is **self-contained**: it carries both the ArchUnit and Konsist dependencies and its
 * own copies of the rules, so it can be dropped into a service as a single test dependency.
 */
abstract class ServiceArchitectureTest(
    private val rootPackage: String,
    private val transactionalPackages: List<String> = listOf("..application.service.."),
) {

    @Nested
    inner class Dependencies : HexagonalArchitectureTest(rootPackage)

    @Nested
    inner class Naming : NamingConventionArchitectureTest(rootPackage)

    @Nested
    inner class CodingGuidelines : BasicCodingGuidelinesTest(rootPackage)

    @Nested
    inner class Transactions : TransactionBoundaryArchitectureTest(rootPackage, transactionalPackages)

    @Nested
    inner class KotlinSource : KotlinSourceGuidelinesTest(rootPackage)
}
