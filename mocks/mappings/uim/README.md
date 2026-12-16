# UIM stubs

WireMock stubs for Oracle UIM resource inventory used by `UimInventoryClient`.

| Stub | Path |
|------|------|
| physical-device-search.json | `GET .../v4/physicalDevice` |
| reserve-resource.json | `POST .../v4/resourceReservation/{id}/reserveResource` |
| physical-device-install.json | `PATCH .../v4/physicalDevice/{id}` (consume/install) |
| unreserve-resource.json | `POST .../v4/resourceReservation/{id}/unreserveResources` |

Configure:

```yaml
wfm.integration.inventory.provider: uim
wfm.integration.inventory.uim.base-url: http://localhost:<wiremock-port>
```

Consume/return on task complete is handled by `AssetInventorySyncService` (PR12): install → INSTALLED, unused → unreserve.
