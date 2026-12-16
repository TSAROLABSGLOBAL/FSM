#!/usr/bin/env python3
"""Complete the next open user task on the FSM E2E walkthrough process."""
import json, sys, urllib.request, urllib.error, pathlib

META = pathlib.Path("docs/presentations/fsm-e2e-walkthrough/meta.json")
HIST = pathlib.Path("docs/presentations/fsm-e2e-walkthrough/history.json")

def call(method, url, body=None, token=None):
    headers = {}
    if token: headers["Authorization"] = f"Bearer {token}"
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    with urllib.request.urlopen(req) as resp:
        raw = resp.read().decode()
        return json.loads(raw) if raw else None

def main():
    notes = " ".join(sys.argv[1:]) or "Completed during presentation walkthrough"
    meta = json.loads(META.read_text())
    login = call("POST", "http://localhost:8080/auth/login", {"username":"admin","password":"Admin@2026!"})
    token = login["access_token"]
    pi = meta["process_instance_id"]
    tasks = call("GET", f"http://localhost:8080/process-instances/{pi}/task-instances", token=token)
    open_tasks = [t for t in tasks if (t.get("status") or "").lower() not in ("completed","cancelled","failed","closed")]
    if not open_tasks:
        print("No open tasks. Process may be complete.")
        print(json.dumps([{"name":t.get("name"),"status":t.get("status")} for t in tasks], indent=2))
        return
    # complete oldest open
    open_tasks.sort(key=lambda t: t.get("created_at") or "")
    t = open_tasks[0]
    tid = t["_id"]
    print(f"Completing: {t.get('name')} ({tid}) status={t.get('status')}")
    result = call("POST", f"http://localhost:8080/task-instances/{tid}/complete", {
        "result": "PASS",
        "notes": notes,
        "walkthrough": True,
    }, token=token)
    print(f"Done -> {result.get('status') if isinstance(result, dict) else result}")

    tasks2 = call("GET", f"http://localhost:8080/process-instances/{pi}/task-instances", token=token)
    hist = []
    if HIST.exists():
        hist = json.loads(HIST.read_text())
    hist.append({
        "completed": t.get("name"),
        "task_id": tid,
        "notes": notes,
        "open_after": [{"id":x["_id"],"name":x.get("name"),"status":x.get("status")} for x in tasks2 if (x.get("status") or "").lower() not in ("completed","cancelled","failed","closed")],
        "all": [{"name":x.get("name"),"status":x.get("status")} for x in tasks2],
    })
    HIST.write_text(json.dumps(hist, indent=2))
    meta["tasks_now"] = hist[-1]["open_after"]
    META.write_text(json.dumps(meta, indent=2))
    print("Open now:")
    for x in hist[-1]["open_after"]:
        print(f"  - {x['status']:10} {x['name']}")

if __name__ == "__main__":
    main()
