# A process engine in 10 minutes

**The question:** what does a process engine coordinate and store, and what does it leave to people, to your
code and to other systems?

**In one sentence:** a process engine keeps track of where each case stands in a long-running process and
continues it when the next thing happens. It does not do the work of the steps.

## One example: a leasing application

MiraVelo leases bikes. A customer applies, the credit rating is checked, someone approves the application, a
contract goes out, and days later the signed contract comes back. Here is that flow, simplified for this page
(the [walkthrough](../walkthrough.md) uses the real model):

![The simplified leasing process: a request arrives, the credit rating is checked, an approver decides with a reminder after three days, the contract is sent, and the process waits for the signature](../images/leasing-simplified.png)

*Blue: the main path. Orange: the reminder after three days. Red: the rejection.*

Nothing in this flow is hard to program. What makes it hard is **time**: the application waits three days for
an approver and two weeks for a signature. During that time the service is restarted, deployed and scaled. A
plain method call cannot wait that long. Something has to remember that application 4711 is waiting for a
signature, and wake it up when the signature or a deadline arrives.

## Model and instance

- The **process model** is the diagram: the steps and their order, drawn once. In these examples it is a BPMN
  file that the engine executes.
- A **process instance** is one case running through that model: the application of one customer. A thousand
  applications are a thousand instances of one model, each at its own position.

## Who does what

| Step in the example | Who does the work | What the engine does |
|---|---|---|
| Leasing request received (start) | your REST controller receives it and asks the engine to start | creates the instance and stores it |
| Check credit rating (service task) | your code, a rule table or another system | calls it or hands out the job, then moves on with the result |
| Solvent? (gateway) | nobody: the data decides | evaluates the condition and picks the path |
| Approve application (user task) | a person | keeps the task open until someone completes it |
| 3 days (timer) | nobody | notices that the time is up and starts the reminder |
| Contract signed (message) | the customer, through your API | finds the waiting instance for this message and continues it |
| A step throws an error | your code reports it | retries, and when the retries are used up, stops this instance and shows an incident to operations |

So the engine **coordinates and remembers**. The **business logic** (is this customer solvent, what does the
contract say) is your code, a person or another system.

## The building blocks

| Building block | What it is |
|---|---|
| **Wait state** | A point where the instance stops and its state is saved: a user task, a message, a timer. Nothing runs, nothing is held in memory |
| **Service task** | A step done by software. The engine calls your code directly or offers the work to a worker, depending on the [integration style](architecture-decisions.md#3-how-does-business-logic-connect) |
| **User task** | A step done by a person. The engine keeps the open task; a task list or your own UI shows it |
| **Message** | Something from outside that an instance waits for. Matching a message to the right instance is called correlation |
| **Timer** | A deadline or a delay. The engine continues the instance when it is due |
| **Process variable** | Data the instance carries, such as an id or the input of a decision |
| **Incident** | An instance that cannot continue without help, usually after its retries are used up |
| **History** | What the engine records about finished steps and instances, for audits and analysis |

The [glossary](glossary.md) has these terms and more.

How exactly state is stored, how timers fire and what a retry does depends on the engine and its
configuration. The examples differ in exactly these points; see
[Architecture decisions](architecture-decisions.md).

## When an engine pays off, and when it does not

*This section is our assessment, not a measured result.*

An engine is one more component to learn, run and upgrade. It tends to pay off when several of these hold:

- the process **waits** for hours or days, for people, other systems or deadlines
- several steps must be **undone or compensated** when a later one fails
- people outside the team need to **see where a case stands** and why it is stuck
- the flow **changes often**, and business and IT discuss it on one diagram
- you need a **record** of who did what and when

A simpler approach is usually enough when:

- the whole flow finishes within one request and one transaction
- there are two or three steps and no waiting: a method, a queue with retries or a status column does the job
- nobody but the developers will ever look at the flow

A status column with a scheduled job is a small, hand-written process engine. That is fine as long as it stays
small. The moment it grows timers, retries, escalations and an admin screen, compare its cost with an engine.

<SelfCheck correct="B">

A leasing application waits three days for a decision. What is the main job of the process engine?

- **A.** Make the business decision itself.
- **B.** Keep the state of the process and continue it when the matching event or timer arrives.
- **C.** Force all involved systems into one shared database.

<details>
<summary>Show the answer</summary>

**B.** A person or your business logic makes the decision; the engine remembers that the application is
waiting and continues it afterwards. How the state is stored and how the timer fires depends on the engine and
its configuration. Look at the [table above](#who-does-what) again, or see it run in the
[walkthrough](../walkthrough.md#4-run-a-case).

</details>

</SelfCheck>

## Next steps

- [Reading BPMN](reading-bpmn.md): the symbols in the diagram above
- [Architecture decisions](architecture-decisions.md): where the engine runs and how your code connects to it
