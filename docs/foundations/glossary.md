# Glossary

Terms as this knowledge base uses them. Engine-specific names are marked.

| Term | Meaning |
|---|---|
| **Abstraction (engine)** | A library that offers engine-neutral interfaces and translates them to one engine with an adapter. Here: the bpm-crafters process-engine-api and VanillaBP |
| **Asynchronous continuation** | Camunda 7: a marker on a step that makes the engine commit before or after it and continue in a background job. It creates a transaction boundary without a visible wait |
| **BPMN** | Business Process Model and Notation, a standard for drawing and executing processes |
| **BPMN error** | A business error a step reports on purpose ("bike unavailable"), which the model handles with an error event. Not a technical failure |
| **Business key** | An id from your domain that identifies an instance, here the id of the leasing application |
| **Compensation** | Undoing a step that has already finished, with a step modelled for that purpose |
| **Correlation** | Matching an incoming message to the instance that waits for it |
| **Delegate** | Camunda 7: a class (`JavaDelegate`) the engine calls for a service task, in the same JVM and transaction |
| **DMN** | Decision Model and Notation, a standard for decision tables. MiraVelo's credit rating is one |
| **Embedded engine** | The engine runs as a library inside your service |
| **External task** | Camunda 7: a service task whose work is put in a list that workers fetch and lock over the engine's API |
| **Gateway** | A branching or merging point in the model |
| **Hexagonal architecture** | The business logic sits in the middle and reaches everything else, the engine included, through ports. Used by every example |
| **History** | What the engine records about past steps and instances |
| **Idempotent** | A step that can run twice with the same result as once. Needed wherever a job can be delivered again |
| **Incident** | An instance that cannot continue without help, usually because a job has no retries left |
| **Job** | A unit of work the engine schedules: a timer, an asynchronous continuation, or in Camunda 8 the work of a service task |
| **Job worker** | Camunda 8: a client that activates jobs of one type, does the work and completes them |
| **Message** | Something from outside that starts an instance or that an instance waits for |
| **Process engine** | Software that executes process models: it stores the state of each instance and continues it when something happens |
| **Process instance** | One case running through a model |
| **Process model** | The description of a process, here a BPMN file |
| **Process variable** | Data stored with an instance |
| **Remote engine** | The engine runs as its own process or cluster; your service reaches it over the network |
| **Service task** | A step done by software |
| **Timer** | A deadline or delay in the model |
| **User task** | A step done by a person |
| **Wait state** | A point where an instance stops and its state is saved until something happens |
| **Worker** | Code that pulls work from the engine and reports the result. Covers external task workers and job workers |
