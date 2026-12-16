# Dashboard & Frontend–Backend Architecture

## Terminology

- **wfmapp** = Frontend app (Next.js). Runs in a Container App (e.g. `ca-wfmapp` or `ca-wfmdemo-wfmapp`).
- **Backend services** = Python services (order, process, vendor, config, scheduler, task, etc.). Each runs in its own Container App in `aca-wfm-env`.

## How the current “browser → dashboard” flow works

1. User opens the dashboard in the browser (e.g. `https://ca-wfmapp..../dashboard`).
2. Next.js serves the page; the **browser** runs React (`dashboard-content.tsx`).
3. The client calls:
   - `orderService.getOrders(...)` → when proxy is on, this becomes **GET same-origin** `/api/backend/order/orders?limit=1000&status=in_progress` (and similar for pending, recent).
   - `processService.getProcessInstances(...)` → `/api/backend/process/process-instances?...`
   - `processService.getTasks(...)` → `/api/backend/process/task-instances?...`
   - `vendorService.getAllTechnicians()` → `/api/backend/vendor/technicians`
4. So the **browser only talks to wfmapp** (same origin). It never calls the Python backends directly.
5. Each request hits the **Next.js server** (running inside the wfmapp container) at routes like `app/api/backend/[service]/[...path]/route.ts`.
6. That **proxy** reads server-only env vars (`ORDER_SERVICE_INTERNAL_URL`, `PROCESS_SERVICE_INTERNAL_URL`, `VENDOR_SERVICE_INTERNAL_URL`, etc.) and **forwards** the request to the corresponding Python service.
7. The Python service responds; the Next.js proxy returns that response to the browser.

So: **Browser → wfmapp only. wfmapp server → Python backends.** CORS is not an issue because the browser never hits the Python backends.

## “Frontend already talks to backend — why can’t it get the data from backend?”

It does. The **backend the browser talks to** is **wfmapp** (the Next.js server). The browser calls wfmapp’s API (`/api/dashboard` or `/api/backend/order|process|vendor`). wfmapp’s server then calls the **Python** services and sends the data back. So the flow is:

- **Browser** → **wfmapp** (receive data here) ← **Python order/process/vendor**

So the frontend *is* talking to “the backend” (wfmapp) and receiving data from it. wfmapp is the backend-for-frontend; it’s the one that talks to the Python microservices and returns aggregated data. We’re not adding a new hop — we’re just making that one place (wfmapp) do the work so the browser gets one response.

## “Frontend needs to be exposed — it can’t be in the backend internal env”

You can have wfmapp in the **same** Container Apps Environment as the Python backends and still have it **publicly exposed**. In Azure Container Apps, **ingress is per app**, not per environment:

- **wfmapp** in `aca-wfm-env`: set **Ingress → External** → it gets a public URL (e.g. `https://ca-wfmapp....azurecontainerapps.io`). Users on the internet can reach it.
- **order-service**, **process-service**, **vendor-service** in the same `aca-wfm-env`: set **Ingress → Internal** → no public URL; only apps in that env (and the same VNet, if configured) can reach them via `*.internal.<env>.azurecontainerapps.io`.

So “same env” does **not** mean “frontend becomes internal-only”. Same env only means they share the same internal DNS so wfmapp can resolve and call the Python apps. wfmapp stays the only public entry point; Python backends stay internal.

If you keep **two environments** (e.g. frontend in `aca-wfm-frontend-external`, backends in `aca-wfm-env`) and they’re in the **same VNet**: internal hostnames (`*.internal.<env>.azurecontainerapps.io`) are still **scoped per environment**. So wfmapp in the frontend env often **cannot** resolve `*.internal.redfield-*` of the backend env unless you add custom/private DNS or VNet integration that links the two. The reliable approach is: **one env**, wfmapp with **external** ingress, Python apps with **internal** ingress.

## Do different environments still matter?

**Yes.** The wfmapp **container** (Next.js server) must be able to **resolve and connect** to the internal URLs you set (e.g. `https://ca-wfmdemo-order-service.internal.redfield-d6619d5d.southindia.azurecontainerapps.io`).

- Internal URLs (`.internal.<env>.azurecontainerapps.io`) are **scoped to that Container Apps Environment**. So `*.internal.redfield-*` is reachable only from apps in the **same** environment (`aca-wfm-env`).
- If wfmapp runs in another environment (e.g. `aca-wfm-frontend-external` with `bluecliff-*`), it **cannot** resolve or reach `*.internal.redfield-*`. So the proxy calls to order/process/vendor will fail (e.g. 404, connection errors, timeouts).

So:

- **Same env**: Put wfmapp in **aca-wfm-env** with the Python backends. Give wfmapp **external** ingress (so it stays public); keep Python apps **internal** ingress only. Set `ORDER_SERVICE_INTERNAL_URL`, `PROCESS_SERVICE_INTERNAL_URL`, `VENDOR_SERVICE_INTERNAL_URL` on wfmapp. Internal URLs work because they share the same env.
- **Different envs**: Either move wfmapp into the same env as backends, or give the Python backends **public** ingress and set those public URLs in wfmapp (less “enterprise” because backends are then on the internet).

## Enterprise approach (recommended)

- **Browser** → only wfmapp (same origin).
- **wfmapp server** → Python backends via **internal** URLs.
- **Python backends** → not exposed to the internet; only wfmapp (and other internal clients) call them.

So the **current design** (proxy + internal URLs) **is** the enterprise approach. The critical part is **deployment**: wfmapp must run in the **same** Container Apps Environment as the backends so that internal hostnames resolve and are reachable.

## Optional: “Backend loads data first, then talks to frontend”

That’s the **BFF (Backend-for-Frontend)** pattern:

- Browser calls **one** endpoint, e.g. **GET /api/dashboard**.
- The **Next.js server** (wfmapp) calls order, process, and vendor services (using internal URLs), aggregates the result, and returns a single JSON payload.
- The dashboard client only calls `/api/dashboard` and renders that data.

Benefits:

- One round-trip from the browser.
- All backend calls are server-side (same as proxy; no CORS).
- Backend URLs stay server-only (no `NEXT_PUBLIC_*` for internal URLs).

**Different envs:** The same rule applies: the wfmapp **server** must still reach the Python backends. So BFF does **not** remove the “same env or public URLs” requirement; it only simplifies the client and reduces the number of browser requests.

## Summary

| Question | Answer |
|----------|--------|
| Who does the browser call? | Only wfmapp (same origin): `/api/backend/order/...`, `/api/backend/process/...`, etc., or a single `/api/dashboard` if we use the BFF. |
| Who talks to Python backends? | The wfmapp **server** (Next.js API routes), using `ORDER_SERVICE_INTERNAL_URL`, etc. |
| Do different envs matter? | Yes. For internal URLs to work, wfmapp must run in the **same** Container Apps Environment as the Python backends. |
| Is “backend gets data, then frontend” the enterprise approach? | Yes. Current proxy is already that; BFF (`/api/dashboard`) is the same idea with one aggregated endpoint. |

---

## Plan & deploy checklist

1. **Code (done)**  
   - Dashboard client tries **GET /api/dashboard** first (BFF). If it returns `metrics` + `recentJobs`, use them.  
   - If BFF fails or is not configured, fallback: browser calls `/api/backend/order|process|vendor` (proxy) as before.  
   - `/api/dashboard/route.ts` and `/api/backend/[service]/[...path]/route.ts` both use server env: `ORDER_SERVICE_INTERNAL_URL`, `PROCESS_SERVICE_INTERNAL_URL`, `VENDOR_SERVICE_INTERNAL_URL`.

2. **Deploy**  
   - Run wfmapp in the **same** Container Apps Environment as the Python backends (e.g. **aca-wfm-env**). Use **external** ingress for wfmapp (so it stays public); Python apps stay **internal** only. Internal URLs then resolve from wfmapp.  
   - On the wfmapp Container App, set env vars (no trailing spaces):  
     - `ORDER_SERVICE_INTERNAL_URL` = `https://ca-wfmdemo-order-service.internal.<that-env>.southindia.azurecontainerapps.io`  
     - `PROCESS_SERVICE_INTERNAL_URL` = `https://ca-wfmdemo-process-service.internal.<that-env>.southindia.azurecontainerapps.io`  
     - `VENDOR_SERVICE_INTERNAL_URL` = `https://ca-wfmdemo-vendor-service.internal.<that-env>.southindia.azurecontainerapps.io`  
   - Rebuild/push wfmapp image only if you changed app code or build-time env (e.g. `NEXT_PUBLIC_USE_BACKEND_PROXY`, SSO). Runtime env vars above do not require a new image.

3. **Will this fix the problem?**  
   - If the issue was “wfmapp in a different env can’t reach internal URLs”, moving wfmapp to the same env as backends and setting the three internal URL env vars will fix it. BFF then works and the dashboard shows data.

## Two envs, same VNet – which URL to use?

If **frontend (wfmapp)** is in one env (e.g. bluecliff) and **backends** in another (e.g. redfield), both in the **same VNet** with VNet communication enabled:

- **Browser (internet):** If you open the backend URL in a browser and get **DNS_PROBE_FINISHED_NXDOMAIN**, that hostname is **not** on the public internet (internal-only or wrong URL). That is expected for internal URLs.
- **wfmapp container:** Set ORDER_SERVICE_INTERNAL_URL (and others) to the **internal** URL, e.g. `https://ca-wfmdemo-order-service.internal.redfield-d6619d5d.southindia.azurecontainerapps.io`. If internal hostnames do not resolve from wfmapp's env, give the backend **external** ingress and use the **Application URL** from the portal (Overview).
- **Exact URL:** Container App → Overview → **Application URL**. Use that value, no trailing space.
