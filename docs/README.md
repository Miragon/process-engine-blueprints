# Where should I start?

This knowledge base explains the ideas behind the [examples](../README.md#examples): what a process engine does,
which decisions come with one, and which example shows each of them. It is not an engine manual and not a
ranking of products.

![One process, the MiraVelo bike leasing, built in 12 examples on 5 engines in 5 integration styles](images/start-one-process.svg)

MiraVelo is a fictional bike brand; its leasing application runs from the first request to an active lease.
Every example builds that one process as a complete service. Because the process, the REST API and the test
scenarios stay the same, the engine and the integration style are the only things that change between two
examples.

## Three ways in

<div class="entry-cards">

- **I am new to process engines.** Start with [A process engine in 10 minutes](foundations/process-engine.md), then [Reading BPMN](foundations/reading-bpmn.md). *15 minutes*
- **I have to decide on an architecture.** Start with [Architecture decisions](foundations/architecture-decisions.md), then [Which example do I need?](choose.md) *25 minutes*
- **I want to run code.** Go to the [Walkthrough](walkthrough.md): one example from the model to a running case. *35 minutes*

</div>

The [learning path](learning-path.md) puts all pages in one order, with a one-hour route.

## If you want to know …

| … | read |
|---|---|
| what an engine does and what stays the job of my application | [A process engine in 10 minutes](foundations/process-engine.md) |
| whether I need an engine at all | [When an engine pays off](foundations/process-engine.md#when-an-engine-pays-off-and-when-it-does-not) |
| how to read the process diagram | [Reading BPMN](foundations/reading-bpmn.md) |
| what "embedded", "remote", "worker" and "abstraction" decide | [Architecture decisions](foundations/architecture-decisions.md) |
| which example fits my situation | [Which example do I need?](choose.md) |
| what happens when a step fails | [FAQ: What happens when a step fails?](faq.md#what-happens-when-a-step-fails) |
| what a term means | [Glossary](foundations/glossary.md) |
| where a claim comes from | [Sources](sources.md) |

## Every page

| Page | The question it answers | Reading time |
|---|---|---|
| [A process engine in 10 minutes](foundations/process-engine.md) | What does an engine coordinate and store, and what does it leave to people, code and other systems? | 10 min |
| [Reading BPMN](foundations/reading-bpmn.md) | How do I read a process diagram, and what is not in it? | 5 min |
| [Architecture decisions](foundations/architecture-decisions.md) | Which separate decisions hide behind "which engine"? | 10 min |
| [Glossary](foundations/glossary.md) | What does this term mean here? | lookup |
| [Which example do I need?](choose.md) | Which example fits my situation, and what does that choice cost? | 10 min |
| [Walkthrough](walkthrough.md) | How does one example hang together, from the model to a running case? | 15 min reading, 20 min running |
| [Learning path](learning-path.md) | In which order do I read and run things? | 2 min |
| [FAQ](faq.md) | What is the short answer? | 5 min |
| [Sources](sources.md) | Where does a claim come from, and what is an opinion? | lookup |

Reading times are estimates and have not been measured with readers yet.

## Solving one concrete problem?

A blueprint is a whole service. If you have one specific problem with an engine, such as testing a process with
its real delegates or sending process events to other systems, the
[process-engine-recipes](https://github.com/Miragon/process-engine-recipes) solve one problem per folder and link
back here for the foundations.

## About this repository

How the repository is built and maintained: [Maintaining](maintaining.md) and the
[architecture decision records](adr/0001-one-repository-with-self-contained-examples.md).
