# Planning system stubs

WireMock stubs for the pluggable planning port (`noop` | `http`).

- `POST /planner/notify` — generic HTTP planning notify (`eventType=planningRequired`, optional `emailRecipients`, `emailSubject`)

Inbound plan-ready callbacks are handled by WFM at `POST /integration/planner/plan-ready` (not stubbed here).
