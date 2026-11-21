# GateWeave

GateWeave is an extensible API gateway organized around two bounded contexts:
the data plane (`gateweave-engine`) and the control plane (`gateweave-center`).

## Modules

| Module                          | Responsibility                                              |
| ------------------------------- | ----------------------------------------------------------- |
| `gateweave-contract`            | Stable integration records, API results and extension SPI   |
| `gateweave-plugin`              | Built-in invokers, filters and codecs                       |
| `gateweave-engine`              | Netty-based data-plane runtime                              |
| `gateweave-center`              | Registration, configuration, releases and management API    |
| `gateweave-spring-boot-starter` | Optional service metadata and registration integration      |
| `gateweave-tests`               | Cross-module architecture, integration and end-to-end tests |
| `gateweave-admin`               | Vue-based control-plane operations interface                |

The engine and center never depend on each other's implementation. They exchange
versioned records from `gateweave-contract` through explicit adapters.

## Package Direction

```text
engine: adapter -> application -> domain
center: web -> application -> domain
        persistence ---------> domain
        configuration -> application + persistence
```

Domain packages are framework independent. Cross-process records and plugin SPI
belong to `gateweave-contract`; vendor SDK types remain inside adapters or plugins.

`gateweave-engine` uses layer-first packages around the request pipeline.
`gateweave-center` uses capability-first packages such as `catalog`, `gateway` and `route`.
Each capability keeps controllers in `web`, request and response records in `web.request`
and `web.response`, use cases in `application`, ports and models in `domain`, and database
implementations in `persistence`.

## Build

```shell
mvn test
```

Run the control plane:

```shell
mvn -pl gateweave-center spring-boot:run
```

Run the data plane:

```shell
mvn -pl gateweave-engine spring-boot:run
```

Build and verify the management interface:

```shell
cd gateweave-admin
npm install
npm run lint
npm run type-check
npm run test:unit -- --run
npm run build
```

## Nginx Load-Balancing Lab

The Nginx deployment lab uses two isolated HTTP services to simulate GateWeave Engine nodes and verifies path
rewriting, request tracing, least-connections load balancing and passive failover.

Validate and start the lab:

```powershell
docker compose --file deploy/nginx/compose.yml config --quiet
docker compose --file deploy/nginx/compose.yml up --detach
pwsh -NoProfile -File deploy/nginx/verify.ps1
```

Stop and remove the lab resources:

```powershell
docker compose --file deploy/nginx/compose.yml down --remove-orphans
```

See [`deploy/nginx/README.md`](deploy/nginx/README.md) for the complete workflow and current boundaries.

Architecture decisions are documented under `docs/adr`.
