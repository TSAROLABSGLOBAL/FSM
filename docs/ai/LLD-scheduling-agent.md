# LLD — Scheduling Intelligence Agent

## Package

`com.wfm.integrated.agent`

## API (`/api/v1/ai`)

| Method | Path |
|--------|------|
| GET | `/health` |
| POST | `/recommendations/scheduling/appointments/{id}` |
| POST | `/recommendations/dispatch/tasks/{id}` |
| GET | `/recommendations?entityType=&entityId=` |
| GET | `/recommendations/{id}` |
| POST | `/recommendations/{id}/approve` |
| POST | `/recommendations/{id}/reject` |
| GET | `/decisions?entityId=` |

## Scoring

`EnhancedSchedulingScorer` = `SchedulingScoring` + 10% SLA weight.

## LLM output schema

```json
{
  "recommendations": [
    {
      "technicianId": "string",
      "rank": 1,
      "confidence": 0.85,
      "factors": ["skill", "travel"],
      "rationale": "string"
    }
  ]
}
```

Post-validation: all `technicianId` values must exist in candidate list.

## Prompt

`classpath:prompts/scheduling-agent-system.txt`
