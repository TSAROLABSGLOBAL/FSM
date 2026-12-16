# Local SharePoint stand-in

Planning documents for demos are stored here when:

```bash
export WFM_DOCUMENTS_PROVIDER=sharepoint
export WFM_SHAREPOINT_BASE_URL=http://localhost:9090
export WFM_SHAREPOINT_LOCAL_PATH="$(pwd)/data/planning-docs"
```

Browse via `http://localhost:8080/api/v1/planning-docs/{filename}`.

Naming (required for attach + app visibility):

`{workOrderId}_{taskId}_{docType}_v{n}_approved.pdf`

Example: `1aade82179b9f2a0f6888188_2720622802a487b4d7269691_planning_v1_approved.pdf`
