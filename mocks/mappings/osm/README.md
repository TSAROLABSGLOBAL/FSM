# OSM stubs

This directory holds WireMock stubs for OSM (TM Forum TMF641 Service Order API) outbound calls.

## Current state
OSM pushes orders **into** WFMBackend via `POST /ingest/osm`. WFM does not currently make
outbound calls to OSM. Add stubs here when WFM gains OSM status-callback or order-query
capabilities.

## Recording from real OSM
Start WireMock in proxy/record mode pointed at the real OSM endpoint:

```bash
docker run --rm -p 9090:8080 \
  -e WIREMOCK_OPTIONS="--proxy-all http://osm-host/tmf-api --record-mappings" \
  -v $(pwd)/mocks:/home/wiremock \
  wiremock/wiremock:3.6.0
```

Interact with the system; stubs are saved here automatically.
