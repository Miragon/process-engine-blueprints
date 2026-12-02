# 🔌 Common Zeebe

**Common Zeebe** is the backbone module for running a service's BPMN workflows on the **Zeebe process
engine**. It is the only place that knows the engine: services that depend on it compile against the
[VanillaBP SPI](https://github.com/vanillabp/spi-for-java) and never touch a Camunda API.

## 🔧 What it contributes

- **The connection to the cluster** — `zeebe-application.yaml` (`vanillabp.adapters.camunda8`: self-managed, REST
  8080 / gRPC 26500, no authentication, for local dev), imported by `EngineAutoConfiguration`. The adapter talks REST.
- **The VanillaBP Camunda 8 adapter** — `io.vanillabp:camunda8-adapter-spring-boot` on the runtime classpath only.
  It builds its own Camunda client, deploys the BPMN and DMN models of the service's workflow module, opens the job
  workers behind the `@WorkflowTask` methods and implements `ProcessService`.

## 🔍 Further details

The adapter's version ends in the Camunda minor it is built for (`2.0.0-8.10`): its client is 8.10.10, and the cluster
has to be 8.10.10 or later, because `job-lease: use` needs it. Dependabot does not read that suffix, so a proposed adapter
version is checked against the minor of the cluster
([ADR-0015](../../../docs/adr/0015-vanillabp-2-outbox-delivery-record-and-its-tables.md)).

The service names its workflow module in `META-INF/workflow-module` and configures it in its `application.yaml`:

```yaml
vanillabp:
  adapters:
    camunda8:
      job-lease: use
      name-clash-avoidance: none
      accept-unscoped-identifiers: true
  workflow-modules:
    bike-leasing:
      adapters:
        camunda8:
          resources-location: classpath:/bpmn
```

## 📌 How to use

Depend on it with `runtime` scope, so neither the Camunda client nor the adapter reaches the compile
classpath of the service:

```xml
<dependency>
    <groupId>io.miragon.blueprint</groupId>
    <artifactId>common-zeebe</artifactId>
    <version>${project.version}</version>
    <scope>runtime</scope>
</dependency>
<dependency>
    <groupId>io.vanillabp</groupId>
    <artifactId>spi-for-java</artifactId>
</dependency>
```
