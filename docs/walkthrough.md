# Walkthrough: one example end to end

**The question:** how does one example hang together, from the model to a running case?

This page follows [`cibseven-embedded`](../examples/cibseven-embedded/README.md) in its Kotlin variant: first
four stops in the code, then a running case. Reading takes about 15 minutes, running about 20. The other
examples have the same stops under different names; the last section says where to look.

![The four stops of the walkthrough: model, glue code, process test, a running case](images/walkthrough-stops.svg)

**You need** for the running part: JDK 21, Docker or Podman, Node.js for the REST scenarios, and a clone of the
repository. Paths below start in `examples/cibseven-embedded/`. The ports 5432 and 8081 must be free.

## 1. The model

`kotlin-gradle/service/app/src/main/resources/bpmn/bike-leasing.bpmn`

![The MiraVelo bike-leasing process of the example](../examples/cibseven-embedded/docs/assets/bike-leasing.png)

Follow the main path once: a leasing request arrives, the credit rating is decided by a DMN table, the contract
is sent, and the process **waits** for the signature, with a reminder after 7 days and a deadline after 14.
Then the insurance policy and the bike order run in parallel, the handover is reported, a withdrawal period
passes, and the lease is active. Everything else in the diagram is what can go wrong: not solvent, not signed,
bike unavailable, application withdrawn.

Symbols you do not know yet are in [Reading BPMN](foundations/reading-bpmn.md).

## 2. The glue: a delegate

`kotlin-gradle/service/app/src/main/kotlin/io/miragon/blueprint/adapter/inbound/cibseven/OrderBikeDelegate.kt`

The service task "Order bike from dealer" names a Spring bean in the model (`#{orderBikeDelegate}`). The engine
calls it when an instance reaches the task:

```kotlin
@Component
class OrderBikeDelegate(
    private val useCase: OrderBikeUseCase,
) : BaseDelegate() {

    override fun executeTask(execution: DelegateExecution) {
        val bikeId = execution.getVariable(FlowNodes.ServiceTaskOrderBike.Variables.BIKE_ID.value) as String
        val orderId = try {
            useCase.orderBike(ApplicationId.of(execution.processBusinessKey), BikeId(bikeId))
        } catch (e: BikeUnavailableException) {
            throw BpmnError(Errors.BIKE_UNAVAILABLE.code, e.message)
        }
        execution.setVariable(FlowNodes.ServiceTaskOrderBike.Variables.ORDER_ID.value, orderId.value)
    }
}
```

Three things to notice:

- The delegate is **translation only**: read a variable, call one use case, write a variable. The business
  logic is in `application/service/OrderBikeService.kt` and knows nothing about the engine.
- A business outcome ("bike unavailable") becomes a **BPMN error**, and the model continues on the error path
  with the user task "Clarify alternative with customer". A technical failure is simply thrown and becomes a
  retry, and in the end an incident.
- `FlowNodes…` and `Errors…` are **generated from the model**. Rename an element in the BPMN file and this code
  stops compiling instead of failing at run time.

The other direction, from your code into the engine, is
`adapter/outbound/cibseven/LeasingProcessAdapter.kt`: it starts an instance when a request is submitted and
correlates the messages "contract signed" and "handover reported" by the application id.

## 3. The proof: a process test

`kotlin-gradle/service/app/src/test/kotlin/io/miragon/blueprint/adapter/process/BikeLeasingProcessTest.kt`

A process test runs the real model with the real delegates on an engine inside the test. Only the use cases are
mocked. The test moves the instance step by step and then checks the path it took:

```kotlin
process.correlateContractSigned(id)
execute(job(FlowNodes.EventContractSigned.ELEMENT_ID, instance)) // forks into insurance + bike order
// …
processEngine.fireTimer(FlowNodes.EventWithdrawalPeriodElapsed)
```

The test fires timers itself, so 14 days pass in milliseconds. There is one test per path through the model,
and the build fails when a path is not covered. Testing in more depth, with two styles side by side, is a recipe
of its own:
[`cibseven-embedded-process-tests`](https://github.com/Miragon/process-engine-recipes/tree/main/recipes/cibseven/embedded-process-tests).

## 4. Run a case

Start Postgres and the service:

```bash
cd examples/cibseven-embedded
docker compose -f stack/docker-compose.yml up -d
cd kotlin-gradle && ./gradlew :service:app:bootRun
```

The service with its embedded engine listens on port 8081. In a second terminal, submit a leasing request:

```bash
curl -s -X POST http://localhost:8081/api/bike-leasing \
  -H 'Content-Type: application/json' \
  -d '{"customerName":"Alice Rider","email":"alice@example.com","age":35,"monthlyNetIncome":3500.0,"bikeId":"BIKE-900","bikeModel":"Gravel Explorer 900"}'
```

The response contains an `applicationId`. Now open the CIB seven web client at
<http://localhost:8081/webapp/#/seven/auth/start> (login `admin` / `admin`) and find the instance: it has
passed the credit rating, sent the contract and **waits** for the signature, at the gateway in front of
"Contract signed". This is the wait state from
[A process engine in 10 minutes](foundations/process-engine.md): nothing runs, the state is in the database, and
you can restart the service without losing the case.

![The CIB seven web client shows the instance: a token waits at the gateway in front of "Contract signed", and the variables of the application are listed below](images/cockpit-waiting.png)

The small blue marker on the diagram is the instance: it sits at the gateway in front of "Contract signed". The
variables below are all the engine knows about the case: ids and the inputs of the credit rating.

To run the whole happy path, including the signature, the handover and the timer, use the REST scenarios:

```bash
cd examples/cibseven-embedded/bruno
npx --yes @usebruno/cli@4.0.0 run 01-happy-path --env local -r
```

## 5. Watch a step fail

```bash
npx --yes @usebruno/cli@4.0.0 run 06-incident-demo --env local -r
```

This scenario orders the bike `BIKE-FAIL`, for which the simulated dealer is down. The job "Order bike from
dealer" fails, the engine retries it three times ten seconds apart, and then stops the instance with an
**incident** that the web client shows. Nothing is lost: once the cause is fixed, operations gives the job new
retries and the instance continues from that step, not from the start. The last request of the scenario does
that. Because this simulated outage is permanent, the job fails again and the incident returns: a retry runs the
work again, it does not repair the cause.

![The web client shows the failed instance: a red marker at "Order bike from dealer" and the incidents tab with one resolved and one open incident of type failedJob](images/cockpit-incident.png)

The red marker sits on "Order bike from dealer". The incidents tab shows the first incident as resolved by the
retry and a new, open one, because the cause is still there.

Compare this with the BPMN error in step 2: "bike unavailable" is an expected business outcome with a modelled
path, "dealer is down" is a technical failure for operations.

Stop the stack with `docker compose -f stack/docker-compose.yml down` in `examples/cibseven-embedded`.

## The same stops in the other examples

| Stop | Embedded examples | Remote and Zeebe examples |
|---|---|---|
| Model | `resources/bpmn/bike-leasing.bpmn` | the same path, with engine-specific attributes |
| Glue | delegates in `adapter/inbound/<engine>` | workers in `adapter/inbound/<engine>` |
| Into the engine | `LeasingProcessAdapter` | `LeasingProcessAdapter`, over the network |
| Proof | `BikeLeasingProcessTest` | `BikeLeasingProcessTest` |
| REST scenarios | `bruno/` | `bruno/`, the same scenarios |

Folder names can differ slightly between examples; each example's README and `AGENTS.md` have the exact layout.
Pick a second example from [the matrix](choose.md#the-examples-side-by-side) and compare the glue code: that is
where the examples differ most.

## Troubleshooting

| What you see | What to do |
|---|---|
| The service does not start and reports a database connection error | Postgres is not running: `docker compose -f stack/docker-compose.yml up -d`, then check `docker compose ps` |
| Port 8081 or 5432 is in use | Stop the other process. The ports are fixed, see the example's `AGENTS.md` |
| `docker` commands fail under Podman | Use `podman compose` with the same arguments |
| A Bruno scenario fails on its first request | The service is not up yet. Wait for the start-up log line and run it again |
