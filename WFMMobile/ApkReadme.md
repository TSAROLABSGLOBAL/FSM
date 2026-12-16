# APK Outside-Network Run Steps

## Current APK

Use the latest working APK from:

```text
WFMMobile/builds/wfmMobile-planning-doc-20260807.apk
```

This APK is built to call the backend through:

```text
https://outlast-cold-mouth.ngrok-free.dev
```

## Start Backend For Outside Network

From the project root:

```powershell
cd D:\MyWork\GIS_FSM\GIS_FSM_App\wfmIntegrated
docker compose up -d postgres wfmbackend
```

Verify backend is running:

```powershell
Invoke-WebRequest http://127.0.0.1:8080/actuator/health
```

Expected result: status code `200`.

## Start Backend Ngrok Tunnel

The APK uses the fixed ngrok URL, so start ngrok with the same domain:

```powershell
npx --yes ngrok http --domain=outlast-cold-mouth.ngrok-free.dev 8080 --log stdout
```

Verify the tunnel:

```powershell
Invoke-WebRequest https://outlast-cold-mouth.ngrok-free.dev/actuator/health -Headers @{ "ngrok-skip-browser-warning" = "true" }
```

Expected result: status code `200`.

## Share APK Download Outside Network

Start a local file server for the builds folder:

```powershell
cd D:\MyWork\GIS_FSM\GIS_FSM_App\wfmIntegrated
python -m http.server 8099 --bind 127.0.0.1 --directory WFMMobile\builds
```

In another terminal, create the public APK download link:

```powershell
npx --yes localtunnel --port 8099
```

Open the URL printed by LocalTunnel and append:

```text
/wfmMobile-planning-doc-20260807.apk
```

If LocalTunnel asks for a password, get it from:

```text
https://loca.lt/mytunnelpassword
```

## Notes

- Keep Docker backend and ngrok running while using the app outside the network.
- If login shows `404`, restart the ngrok backend tunnel with the fixed domain above.
- If login shows `401`, the backend route is working; check the email/password.
- Do not rebuild the APK unless the mobile source or backend URL changes.
