# SharePoint document stubs

- `POST /sharepoint/documents` — register/attach planning document metadata

For local demos, point WFM at a folder instead of real SharePoint:

```bash
export WFM_DOCUMENTS_PROVIDER=sharepoint
export WFM_SHAREPOINT_BASE_URL=http://localhost:9090
export WFM_SHAREPOINT_LOCAL_PATH="$(pwd)/data/planning-docs"
```

Files land under `data/planning-docs/` and are browsable at
`http://localhost:8080/api/v1/planning-docs/{filename}`.
