# Mock Gateway — Team Quickstart

A short guide to testing WFMBackend integrations without real external services (BPMN, Paperless, Expo, OSM, UIM).

**Full guide:** [mock-gateway-guide.html](./mock-gateway-guide.html)

---

## What it is

One **WireMock** server stands in for all external HTTP APIs. Stubs are plain JSON files in `mocks/` — no Java changes needed to add a new response.

```
WFMBackend  ──HTTP──▶  Mock Gateway (WireMock)  ◀──  mocks/mappings/*.json
```

- **Tests:** WireMock starts on a random port via `MockGateway`
- **Local dev:** Docker Compose serves the same stubs on port **9090**

---

## Folder layout

```
mocks/
├── mappings/          ← stub files go here (WireMock loads these recursively)
│   ├── bpmn/
│   ├── paperless/
│   ├── expo/
│   ├── osm/
│   └── uim/
└── __files/           ← optional large response bodies
```

**Rule:** Put stubs in `mocks/mappings/{system}/`, not directly under `mocks/`.

---

## Add a stub (3 steps)

1. Create `mocks/mappings/{system}/{name}.json`
2. Give it a valid UUID in the `"id"` field (`uuidgen` or `python3 -c "import uuid; print(uuid.uuid4())"`)
3. Define the request to match and the response to return

**Minimal example:**

```json
{
  "id": "a4628b7e-12b1-4ea8-8c9a-d8c98cc234fe",
  "name": "BPMN start process — success",
  "request": {
    "method": "POST",
    "urlPathPattern": "/processes/[^/]+/start"
  },
  "response": {
    "status": 200,
    "headers": { "Content-Type": "application/json" },
    "jsonBody": {
      "execution_id": "exec-mock-1",
      "tasks": [{ "id": "task-mock-1", "name": "Install Task", "status": "ready" }]
    }
  }
}
```

WireMock picks up new files on the next test run (or after a Docker reset).

---

## Write a test

Use the shared `MockGateway` helper and point the client at `WM.baseUrl()`.

**Pattern A — no Spring (preferred, fastest):**

```java
@RegisterExtension
static final WireMockExtension WM = MockGateway.extension();

@BeforeEach
void setUp() {
    IntegrationProperties props = new IntegrationProperties(
        new IntegrationProperties.Bpmn("spiff", WM.baseUrl()), /* ... */);
    client = new SpiffBpmnEngineClient(props, RestClient.builder());
}

@Test
void startProcess_returnsExecutionId_fromGatewayStub() {
    BpmnStartResponse response = client.startProcess("FiberFeasibility", request);
    assertThat(response.executionId()).isEqualTo("exec-mock-1");
}
```

**Pattern B — full Spring context** (when you need `@Autowired` beans):

```java
@RegisterExtension
static final WireMockExtension WM = MockGateway.extension();

@DynamicPropertySource
static void props(DynamicPropertyRegistry r) {
    r.add("wfm.paperless.base-url", WM::baseUrl);
}
```

**Verify the backend sent the right request:**

```java
WM.verify(postRequestedFor(urlPathMatching("/processes/WirelessProvisioning/start")));
```

See `SpiffBpmnEngineClientGatewayTest.java` for a working example.

---

## Run locally with mocks

```bash
# Start WireMock (port 9090)
docker compose --profile mocks up mock-gateway -d

# Point backend at the gateway
BPMN_ENGINE_URL=http://localhost:9090 \
PAPERLESS_SERVICE_URL=http://localhost:9090 \
EXPO_PUSH_URL=http://localhost:9090/--/api/v2/push/send \
./scripts/dev-run-backend.sh
```

**Useful URLs:**

| URL | Purpose |
|-----|---------|
| http://localhost:9090/__admin/mappings | See loaded stubs |
| http://localhost:9090/__admin/requests | Debug unmatched requests (404s) |

---

## Quick reference

| Task | How |
|------|-----|
| Add a stub | `mocks/mappings/{system}/{name}.json` with UUID `id` |
| Use in tests | `MockGateway.extension()` + `WM.baseUrl()` |
| Override Spring URL | `@DynamicPropertySource` → `r.add("…", WM::baseUrl)` |
| Test error cases | Add a second stub with a more specific matcher (exact path wins) |
| Record from real API | WireMock `--proxy-all` + `--record-mappings` (scrub PII before commit) |

---

## Common gotchas

| Problem | Fix |
|---------|-----|
| `MappingFileException` about UUID | `"id"` must be a real 36-char UUID |
| Stub not matched (404) | Check `__admin/requests` — fix `urlPath` vs `urlPathPattern` |
| IDE can't find `mocks/` | Set working directory to `WFMBackend/` (Gradle sets `mocks.dir` automatically) |
| Sensitive data in recorded stubs | Review and replace tokens/PII before committing |

---

## Systems covered today

| System | Stub folder | Example stub |
|--------|-------------|--------------|
| BPMN (Spiff) | `mocks/mappings/bpmn/` | `start-process.json` |
| Paperless | `mocks/mappings/paperless/` | `list-documents.json` |
| Expo Push | `mocks/mappings/expo/` | `push-send.json` |
| OSM / UIM | `mocks/mappings/osm/`, `uim/` | placeholders — record from test env |

No changes to `MockGateway.java` are needed when adding a new system — just add a folder and JSON files.
