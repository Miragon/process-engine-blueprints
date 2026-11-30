# Reading BPMN

**The question:** how do I read a process diagram, and what is *not* in it?

**In one sentence:** BPMN is a standard notation for processes. A handful of symbols is enough to follow the
MiraVelo process; you do not need to learn the whole standard.

## Eight symbols

![The simplified leasing process, used below to explain each symbol](../images/leasing-simplified.png)

*Blue: the main path. Orange: the reminder after three days. Red: the rejection.*

Read the diagram from left to right, along the arrows.

| Symbol in the diagram | Name | Meaning |
|---|---|---|
| Thin circle with an envelope, "Leasing request received" | **Message start event** | The process starts when this message arrives. Each message starts a new instance |
| Box with gears, "Check credit rating" | **Service task** | Software does this step |
| Box with a person, "Approve application" | **User task** | A person does this step. The process waits until the task is completed |
| Diamond with an X, "Solvent?" | **Exclusive gateway** | A decision: exactly one outgoing path is taken. The labels "Yes" and "No" stand for conditions on data |
| Double circle with an envelope, "Contract signed" | **Message catch event** | The process waits here until the message arrives |
| Dashed double circle with a clock on the edge of a task, "3 days" | **Timer boundary event** | If the task is still open after the time, the path from the clock starts. Dashed means the task stays open (non-interrupting); a solid border would cancel it |
| Thick circle, "Leasing active" | **End event** | This path is finished. A process can have several end events, one per outcome |
| Arrow | **Sequence flow** | The order of the steps |

The full MiraVelo model adds a few more: a parallel gateway (a diamond with a plus: all paths run), sub-processes,
an error boundary event (a lightning bolt: the task reports a business error) and compensation (a rewind symbol:
undo a finished step). The [walkthrough](../walkthrough.md#1-the-model) shows them in the real diagram.

## A model is not the whole application

A BPMN diagram that people can read and a BPMN file that an engine can execute are the same notation, but not
the same amount of information.

| In the diagram | Only in the executable file or the code |
|---|---|
| "Check credit rating" is a step done by software | which code runs: a class, an expression or a job type |
| "Solvent?" has a Yes and a No path | the exact condition, for example an expression over a process variable |
| "3 days" | the duration in a machine format (`P3D`) |
| "Contract signed" is a message | the message name and how it finds the right instance |
| nothing | retries, transaction boundaries, who may work on a user task, how long history is kept |
| nothing | the business logic itself: how the credit rating is computed, what the contract contains |

Two consequences:

- **The model is not automatically portable.** The executable details use engine-specific attributes. A model
  written for a Camunda 7 compatible engine does not run unchanged on Camunda 8, and the other way round. Compare
  `bike-leasing.bpmn` in `examples/cibseven-embedded` and in `examples/zeebe-native`: the picture is the same,
  the technical attributes differ.
- **A correct diagram does not prove a correct application.** The process tests in each example run the model
  together with the code behind it; see the [walkthrough](../walkthrough.md#3-the-proof-a-process-test).

## Going deeper

This page is enough to read the examples. It is not a BPMN course: modelling well (naming, granularity, when to
use which event) is its own skill, and the Miragon trainings teach it with this same MiraVelo process.

## Next steps

- [Architecture decisions](architecture-decisions.md): how the service tasks in the diagram reach your code
- [Glossary](glossary.md)
