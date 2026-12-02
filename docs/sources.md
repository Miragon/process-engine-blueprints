# Sources

**Research date: 2026-11-30.** Product facts change: licences, versions and support periods on this page were
true on that date. Check the linked page before you rely on one.

## How claims are marked

- A tag such as `[S2]` after a statement points to an entry below. These are the vendors' and projects' own
  pages.
- **Opinion** marks an assessment by the authors. It has no source because it is a judgement.
- Statements about the examples ("the embedded examples use delegates") are backed by the code in this
  repository: `examples/*/blueprint.yaml`, the build files and the sources the page links to.

## Engines

| Tag | Statement | Source |
|---|---|---|
| S1 | Camunda 7 Community Edition is end of life; its last release is 7.24.0 (October 2025) and the repository is archived. The Enterprise Edition is in long-term support, with standard support until April 2030 and paid extended support until April 2032 | [camunda-bpm-platform on GitHub](https://github.com/camunda/camunda-bpm-platform), [Camunda 7 enterprise announcement](https://docs.camunda.org/enterprise/announcement/) |
| S2 | CIB seven is an open-source fork of the Camunda 7 Community Edition under the Apache License 2.0, backed by CIB software GmbH. Besides the community edition there are paid editions, including long-term support | [cibseven.org](https://cibseven.org/), [cibseven on GitHub](https://github.com/cibseven/cibseven) |
| S3 | Operaton is a community-driven fork of the Camunda 7 Community Edition under the Apache License 2.0. The project states that no single vendor controls it. No foundation or legal entity was named when we checked | [operaton.org](https://operaton.org/), [operaton on GitHub](https://github.com/operaton/operaton) |
| S4 | Fluxnova builds on the Camunda 7 engine, is licensed under the Apache License 2.0 and is hosted and governed by FINOS. It was developed in partnership with Fidelity Investments, NatWest Group, Deutsche Bank and Capital One | [fluxnova.finos.org](https://fluxnova.finos.org/), [fluxnova-bpm-platform on GitHub](https://github.com/finos/fluxnova-bpm-platform) |
| S5 | Since Camunda 8.6, Zeebe, Operate, Tasklist, Identity and Optimize are under the Camunda License 1.0. Production use of Self-Managed requires a purchased enterprise licence | [Camunda licences](https://docs.camunda.io/docs/reference/licenses/) |
| S6 | Zeebe consists of clients, gateways, brokers and exporters; clients connect to the gateway over REST and gRPC. Since 8.8, Zeebe, Operate, Tasklist and Identity ship as one orchestration cluster | [Zeebe architecture](https://docs.camunda.io/docs/components/zeebe/technical-concepts/architecture/), [Orchestration cluster](https://docs.camunda.io/docs/components/orchestration-cluster/) |
| S7 | A Camunda 8 job that is not completed within its timeout is handed to another worker. Jobs can therefore be worked on more than once, and worker code must be idempotent | [Job workers](https://docs.camunda.io/docs/components/concepts/job-workers/) |
| S8 | Temporal is a durable execution platform whose workflows are written as application code. Its server is MIT licensed | [What is Temporal?](https://docs.temporal.io/temporal), [Temporal server licence](https://github.com/temporalio/temporal/blob/main/LICENSE) |

## Abstractions

| Tag | Statement | Source |
|---|---|---|
| S9 | The bpm-crafters process-engine-api is a vendor-independent API for the main capabilities of a process engine, under the Apache License 2.0, with adapters for Camunda 7, Camunda 8, CIB seven and Operaton | [process-engine-api documentation](https://bpm-crafters.github.io/process-engine-api-docs/), [process-engine-api on GitHub](https://github.com/bpm-crafters/process-engine-api) |
| S10 | VanillaBP is a service provider interface for workflow systems, under the Apache License 2.0, with adapters for Camunda 7 and Camunda 8, among others | [VanillaBP SPI for Java on GitHub](https://github.com/vanillabp/spi-for-java) |

## Engine behaviour

The Camunda 7 manual is the common ancestor of the forks' documentation; CIB seven and Operaton publish their
own versions of the same pages.

| Tag | Statement | Source |
|---|---|---|
| S11 | In Camunda 7 compatible engines, the engine continues an instance within one transaction until it reaches a wait state; a failure rolls back to the last wait state. With an embedded engine, this transaction can be the one your code uses | Transactions in processes: [Camunda 7](https://docs.camunda.org/manual/7.24/user-guide/process-engine/transactions-in-processes/), [CIB seven](https://docs.cibseven.org/manual/latest/user-guide/process-engine/transactions-in-processes/), [Operaton](https://docs.operaton.org/docs/documentation/user-guide/process-engine/transactions-in-processes/) |
| S12 | An external task puts a unit of work in a list that workers poll, lock and complete | External tasks: [Camunda 7](https://docs.camunda.org/manual/7.24/user-guide/process-engine/external-tasks/), [CIB seven](https://docs.cibseven.org/manual/latest/user-guide/process-engine/external-tasks/), [Operaton](https://docs.operaton.org/docs/documentation/user-guide/process-engine/external-tasks/) |
| S13 | A delegate is a class that implements `JavaDelegate` and is called by the engine for a service task | Delegation code: [Camunda 7](https://docs.camunda.org/manual/7.24/user-guide/process-engine/delegation-code/), [CIB seven](https://docs.cibseven.org/manual/latest/user-guide/process-engine/delegation-code/), [Operaton](https://docs.operaton.org/docs/documentation/user-guide/process-engine/delegation-code/) |

## Not yet checked

- The pages have not been read by test readers; reading times are estimates.
- No page has been reviewed by the engine vendors or projects.
- Version numbers in [Which example do I need?](choose.md#the-examples-side-by-side) are the ones the examples
  pin, read from their build files, not the engines' latest releases.
