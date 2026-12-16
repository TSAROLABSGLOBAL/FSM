# WFM Unified — Mobile App (React Native / Expo)

> **wfmIntegrated:** Point at the Java monolith with `EXPO_PUBLIC_WFM_BACKEND_URL=http://localhost:8080` in `.env.local` (see `.env.example`). Start backend: `docker compose up -d` from repo root, then `npx expo start` here.

Field Service Management mobile application built with React Native and Expo SDK 54. Supports three user roles (Admin, Manager, Technician) with offline-first architecture and real-time sync to backend microservices.

---

## Table of Contents

1. [Simple Setup Flow (High-Level)](#simple-setup-flow-high-level)
2. [System Setup (Android Emulator + App Install)](#system-setup-android-emulator--app-install)
3. [What's Been Built](#whats-been-built)
4. [Architecture](#architecture)
5. [Prerequisites](#prerequisites)
6. [Local Development — Quick Start](#local-development--quick-start)
7. [Running on Devices & Emulators](#running-on-devices--emulators)
8. [Connecting to Real Backend APIs](#connecting-to-real-backend-apis)
9. [Starting the Backend Services](#starting-the-backend-services)
10. [URL Configuration Reference](#url-configuration-reference)
11. [Local system setup for Android push testing](#local-system-setup-for-android-push-testing)
12. [Phase 1: Push notifications (technicians)](#phase-1-push-notifications-technicians)
13. [Debugging](#debugging)
14. [Running via Web Browser](#running-via-web-browser)
15. [Building the APK (Android)](#building-the-apk-android)
16. [Building for iOS](#building-for-ios)
17. [Deploying the APK](#deploying-the-apk)
18. [Demo Credentials](#demo-credentials)
19. [Project Structure](#project-structure)
20. [Troubleshooting](#troubleshooting)

---

## Simple Setup Flow (High-Level)

Use this when you just want to run `wfmMobile` quickly on an Android emulator.

### Step 1: One-time installs

- Install Node.js (18+)
- Install Android Studio (with SDK + Emulator)
- Clone this repository

### Step 2: Start backend (from repo root)

```bash
cd wfmUnified
docker compose up -d
```

### Step 3: Open emulator

- Start an Android emulator in Android Studio (Google Play image preferred)
- Confirm device is available:

```bash
adb devices
```

### Step 4: Run mobile app (from `wfmMobile/`, 2 terminals)

**Terminal 1**
```bash
npx expo start --clear
```

**Terminal 2**
```bash
npm run android
```

### Step 5: Verify

- App installs on emulator
- Login screen appears
- If backend is up, real data loads

### Step 6: Stop

- Stop Metro: `Ctrl + C` in Terminal 1
- Stop backend (optional):

```bash
docker compose down
```

For detailed troubleshooting, environment setup, and push notifications, continue to the full sections below.

---

## System Setup (Android Emulator + App Install)

This section is the quickest path to set up your system and run/install `wfmMobile` on an Android emulator using **two terminals**.

### 1) One-time setup (Windows)

1. Install **Node.js 18+** and npm.
2. Install **Android Studio** with:
   - Android SDK
   - Android SDK Platform-Tools (`adb`)
   - Android Emulator
3. In Android Studio, create an emulator (AVD), preferably a **Google Play** image.
4. Clone/open this repository and go to:

```bash
cd wfmMobile
npm install
```

### 2) Start backend services (from repo root)

From `wfmUnified/` (not from `wfmMobile/`):

```bash
docker compose up -d
docker compose ps
```

Recommended minimum services for mobile flows: `config_service`, `vendor_service`, `process_service`, `notification_service`, `task_service`.

### 3) Open Android emulator

- Start emulator from Android Studio Device Manager.
- Verify device is visible:

```bash
adb devices
```

You should see an emulator entry like `emulator-5554`.

### 4) Run app with two terminals (your current flow)

Open **two CMD/PowerShell windows** in `wfmMobile/`.

**Terminal 1 (Metro bundler):**

```bash
npx expo start --clear
```

**Terminal 2 (build/install app on emulator):**

```bash
npm run android
```

This compiles the Android dev build and installs `wfmMobile` on the running emulator.

### 5) Daily run order

1. Start Docker services (`docker compose up -d`) from repo root.
2. Start Android emulator.
3. In `wfmMobile/`, run Terminal 1: `npx expo start --clear`.
4. In `wfmMobile/`, run Terminal 2: `npm run android`.
5. Log in to the app.

### 6) If installation fails

- `adb devices` is empty: start emulator first.
- Build cache issues: run `npx expo start --clear` again.
- Native dependency mismatch after config/plugin changes:

```bash
npx expo prebuild --platform android
npm run android
```

---

## What's Been Built

### Authentication

- Login with enterprise email + password (connects to config_service `/auth/login`)
- Google OAuth button (placeholder — ready for expo-auth-session integration)
- Registration flow
- JWT token stored securely via `expo-secure-store`
- Auto-restores session on app launch via `/auth/verify`
- Falls back to mock auth when backend is unreachable

### Technician Role

- **Task List** — "My Tasks" and "Unassigned Tasks" tabs with pull-to-refresh
- **Task Detail** — full task info grid with status, priority, schedule, location, skills
- **Status Workflow** — Accept → Start → On Hold → Complete / Reject
- **Self-Assign** — pull any unassigned task onto yourself; manager gets notified
- **Documents** — upload photos (camera), videos (gallery), files (document picker), audio recordings; download and delete documents via task_service API
- **Comments/Notes** — add multiple comments until task is completed; view all comments with author and timestamp
- **Profile Editing** — update name, phone, address, skills, work schedule, max concurrent tasks

### Manager Role (everything Technician can do, plus)

- **Team Management** — view all technicians in their vendor/company
- **Add/Edit/Delete** technicians with skills, experience, capacity
- **Task Override** — view any technician's tasks, override status (reopen, hold, complete)
- **Reassign Tasks** — reassign a task from one technician to another with picker
- **Rate Technicians** — 1-5 star rating
- **Call Technicians** — tap-to-call via phone dialer

### Admin Role (everything Manager can do, plus)

- **All Users View** — list every user across all vendors with role filter
- **Vendor Management** — full CRUD for vendor companies (name, contact, capabilities, rating)
- **Add Users to Vendors** — create technicians or managers (leads) under any vendor
- **Call Anyone** — tap-to-call any vendor or technician
- **View Tasks** — view any user's task summary

### Offline-First

- Mock data services provide full functionality when backend is unreachable
- AsyncStorage mutation queue for offline status changes
- Automatic retry on reconnection

---

## Architecture

```
src/
├── domain/                  # Pure business types (zero dependencies)
│   ├── entities/
│   │   ├── User.ts          # User, UserRole, AuthSession, ScheduleSlot
│   │   └── Task.ts          # Task, TaskStatus, MediaAttachment
│   └── repositories/
│       └── index.ts         # IAuthRepository, ITaskRepository, IUserRepository
│
├── data/                    # Data layer (API, mock, local storage)
│   ├── api/
│   │   ├── apiClient.ts     # Axios instances for all 7 backend services
│   │   ├── taskService.ts   # Task CRUD, documents, notes, assignment
│   │   ├── vendorService.ts # Vendor CRUD, technician CRUD, leads
│   │   └── notificationService.ts
│   ├── mock/
│   │   ├── MockAuthService.ts
│   │   ├── MockTaskService.ts
│   │   └── MockUserService.ts
│   └── repositories_impl/
│       ├── AuthRepositoryImpl.ts
│       ├── TaskRepositoryImpl.ts
│       └── UserRepositoryImpl.ts
│
└── presentation/            # UI layer
    ├── navigation/
    │   ├── AuthContext.tsx   # Auth state management (real + mock fallback)
    │   └── RootNavigator.tsx # Role-based navigation (admin/manager/tech)
    └── screens/
        ├── auth/            # LoginScreen, RegisterScreen
        ├── technician/      # TaskListScreen, TaskDetailScreen
        ├── manager/         # ManagerTeamScreen
        ├── admin/           # AdminUsersScreen
        └── shared/          # ProfileScreen, EditProfileScreen
```

### Backend Services the App Connects To


| Service              | Port | Purpose                                      |
| -------------------- | ---- | -------------------------------------------- |
| config_service       | 8002 | Authentication (login, verify, register)     |
| scheduler_service    | 8004 | Job scheduling                               |
| order_service        | 8008 | Work orders                                  |
| vendor_service       | 8009 | Vendors, technicians, leads, task assignment |
| process_service      | 8010 | Task instances, status, completion           |
| notification_service | 8012 | Push/in-app notifications                    |
| task_service         | 8013 | Document upload/download, task notes         |


---

## Prerequisites


| Tool           | Version   | Install                                                                                     |
| -------------- | --------- | ------------------------------------------------------------------------------------------- |
| Node.js        | 18+       | [https://nodejs.org](https://nodejs.org)                                                    |
| npm            | 9+        | Comes with Node.js                                                                          |
| Java JDK       | 17        | Required for local Android Gradle builds; avoid running Gradle with JDK 25                  |
| Expo CLI       | (via npx) | `npx expo --version`                                                                        |
| Android Studio | Latest    | [https://developer.android.com/studio](https://developer.android.com/studio) (for emulator) |
| Xcode          | 15+       | Mac App Store (for iOS simulator)                                                           |
| EAS CLI        | Latest    | `npm install -g eas-cli` (for building APK)                                                 |


For quick UI testing on a phone, install **Expo Go** from the Play Store or App Store.

**Android push notifications** do not run in Expo Go on this project (Expo SDK 54 — see `src/services/pushNotifications.ts`). Use a **development build** (`expo run:android`, or EAS `development` profile) on an emulator with Google Play or on a physical device, as described in [Local system setup for Android push testing](#local-system-setup-for-android-push-testing).

### Windows Android build environment

Before running `npm run android`, make sure the shell uses JDK 17 and can find the Android SDK:

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
java -version
```

If Gradle reports `Unsupported class file major version 69`, it is running with JDK 25. Re-run the commands above or set `JAVA_HOME` to JDK 17 in your Windows user environment variables.

If Gradle reports `SDK location not found`, create `android/local.properties` with your SDK path:

```properties
sdk.dir=C\:\\Users\\YOUR_USER\\AppData\\Local\\Android\\Sdk
```

---

## Local Development — Quick Start

```bash
# 1. Navigate to the mobile app directory
cd wfmMobile

# 2. Install dependencies (if not done already)
npm install

# 3. Start the Expo dev server
npx expo start
```

This opens the Expo developer menu in your terminal with options:

- Press `a` to open on Android emulator (Expo Go mode)
- Press `i` to open on iOS simulator
- Press `w` to open in web browser
- Scan the QR code with Expo Go on your phone

If you see `No development build (...) is installed`, switch to Expo Go (`s`) and retry.

### Stopping the Dev Server

Press `Ctrl+C` in the terminal to stop the Expo dev server.

---

## Running on Devices & Emulators

### Android Emulator

For **JavaScript-only** work with Expo Go:

```bash
# Make sure Android Studio emulator is running, then:
npm run android:go
# equivalent: npx expo start --localhost --go --android
```

For **native features including push notifications**, use a **development build** and a system image **with Google Play** (see [Local system setup for Android push testing](#local-system-setup-for-android-push-testing)):

```bash
npm run android
# equivalent: npx expo run:android
```

If `adb devices` is empty, start an AVD first:

```bash
emulator -list-avds
emulator -avd Pixel_5   # replace with your AVD name
```

### iOS Simulator (macOS only)

```bash
# Make sure Xcode is installed, then:
npx expo start --ios
```

### Physical Android Device

**Expo Go (no push on Android here):** Install Expo Go, run `npx expo start`, scan the QR code, same Wi-Fi as the PC.

**Development build (push, FCM, full native stack):** Use `npm run android:device` with USB debugging and a `.env.local` that points at your PC’s LAN IP — see [Local system setup for Android push testing](#local-system-setup-for-android-push-testing).

### Physical iOS Device

1. Install **Expo Go** from Apple App Store
2. Run `npx expo start` on your computer
3. Scan the QR code with your iPhone Camera app
4. It will open in Expo Go automatically

---

## Connecting to Real Backend APIs

### Step 1: Create environment file

Create a `.env` file in the `wfmMobile/` directory:

```bash
# For Android Emulator (default — uses 10.0.2.2 which maps to host localhost)
# No .env needed, defaults work out of the box.

# For Physical Device on same LAN:
EXPO_PUBLIC_API_HOST=192.168.1.100   # Your computer's LAN IP address

# Or override individual service URLs:
EXPO_PUBLIC_AUTH_URL=http://192.168.1.100:8002
EXPO_PUBLIC_ORDER_URL=http://192.168.1.100:8008
EXPO_PUBLIC_VENDOR_URL=http://192.168.1.100:8009
EXPO_PUBLIC_PROCESS_URL=http://192.168.1.100:8010
EXPO_PUBLIC_TASK_URL=http://192.168.1.100:8013
EXPO_PUBLIC_SCHEDULER_URL=http://192.168.1.100:8004
EXPO_PUBLIC_NOTIFICATION_URL=http://192.168.1.100:8012
```

### Step 2: Find your computer's LAN IP

```bash
# macOS
ifconfig | grep "inet " | grep -v 127.0.0.1

# Linux
hostname -I

# Windows
ipconfig
```

### Step 3: Restart Expo (env changes require restart)

```bash
# Clear cache and restart
npx expo start --clear
```

### For Production / Staging Deployments

Point to your deployed backend URLs:

```bash
EXPO_PUBLIC_API_HOST=api.yourcompany.com
# or individually:
EXPO_PUBLIC_AUTH_URL=https://auth.yourcompany.com
EXPO_PUBLIC_VENDOR_URL=https://vendor-api.yourcompany.com
# ... etc
```

---

## Starting the Backend Services

WFMMobile talks to the **WFMBackend** Java monolith on port **8080**. All previously separate Python services (auth/order/process/vendor/task/notification/scheduler) are routed through the same backend; PostgreSQL is the only datastore.

### Option A: Docker Compose (Recommended)

From the wfmIntegrated repo root:

```bash
cp .env.sample .env       # DATABASE_URL, DATABASE_USERNAME, DATABASE_PASSWORD, JWT_SECRET_KEY
docker compose up -d postgres wfmbackend
docker compose ps
docker compose logs -f wfmbackend
docker compose down
```

### Option B: Run WFMBackend on the host (for debugging)

```bash
./scripts/dev-up-postgres.sh      # local Postgres on :5432
./scripts/seed-postgres.sh        # apply schema + seed sample data
./scripts/dev-run-backend.sh      # WFMBackend on :8080
```

### Verify the backend is running

```bash
curl http://localhost:8080/health

curl -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"Admin@2026!"}'
```

---

## URL Configuration Reference

All URLs are configured in `src/data/api/apiClient.ts`. They resolve in this priority:

1. **Environment variable** (from `.env` file)
2. **Derived from `EXPO_PUBLIC_API_HOST`** (e.g., `http://{host}:{port}`)
3. **Default** (`http://10.0.2.2:{port}` — Android emulator localhost alias)


| Environment Variable           | Default              | Backend Service            |
| ------------------------------ | -------------------- | -------------------------- |
| `EXPO_PUBLIC_API_HOST`         | `10.0.2.2`           | Base host for all services |
| `EXPO_PUBLIC_AUTH_URL`         | `http://{host}:8002` | config_service             |
| `EXPO_PUBLIC_ORDER_URL`        | `http://{host}:8008` | order_service              |
| `EXPO_PUBLIC_VENDOR_URL`       | `http://{host}:8009` | vendor_service             |
| `EXPO_PUBLIC_PROCESS_URL`      | `http://{host}:8010` | process_service            |
| `EXPO_PUBLIC_TASK_URL`         | `http://{host}:8013` | task_service               |
| `EXPO_PUBLIC_SCHEDULER_URL`    | `http://{host}:8004` | scheduler_service          |
| `EXPO_PUBLIC_NOTIFICATION_URL` | `http://{host}:8012` | notification_service       |


---

## Local system setup for Android push testing

This flow runs the **wfmUnified** backends on your PC and the **wfmMobile** app on an **Android emulator (Google Play image)** or a **physical Android device**, so technicians can register an Expo push token and receive notifications from `notification_service` (port **8012**).

### 1. Start the backend on your machine

From the **repository root** (`wfmUnified/`), not `wfmMobile/`:

```bash
docker compose up -d
docker compose ps
```

Ensure at least **config** (8002), **vendor** (8009), **process** (8010), **notification** (8012), and **task** (8013) are up if you plan to assign tasks and send mixed in-app + push traffic. Compose may also load a root `.env` for shared secrets; align `NOTIFICATION_INTERNAL_API_KEY` with other services if you change defaults.

Quick checks from the host:

```bash
curl http://localhost:8002/health
curl http://localhost:8012/health
```

For notification delivery behavior:

- Set **`EXPO_PUSH_MOCK=true`** on the backend if you only want to validate HTTP wiring and Postgres writes without calling Expo's push API (still useful for plumbing).
- With **`EXPO_PUSH_MOCK=false`**, the service calls Expo; your Expo project should have **FCM** configured ([Expo push notifications setup](https://docs.expo.dev/push-notifications/push-notifications-setup/)).

### 2. Install and configure the mobile app

```bash
cd wfmMobile
npm install
```

**Firebase / FCM — `google-services.json`**

The Android native project expects Firebase config at `wfmMobile/google-services.json` (see `app.json` → `android.googleServicesFile`). Add the file from your Firebase console (project linked to your Expo app / FCM). Without it, `getExpoPushTokenAsync` may fail with Firebase-related errors on device or emulator.

**Environment variables**

| Scenario | What to set |
| -------- | ----------- |
| **Android emulator** on the same PC as Docker | Usually **nothing**: defaults use host `10.0.2.2` for service ports (see `src/data/api/apiClient.ts`). |
| **Physical device** on the same Wi‑Fi as the PC | Set your PC’s **LAN IPv4** so the phone can reach the host. Copy `device.env.example` to **`.env.local`** in `wfmMobile/`, replace `192.168.x.x`, and set `EXPO_PUBLIC_USE_MOCK=false`. Expo merges `.env.local` over `.env`. |

On **Windows**, if requests time out from a phone, allow **inbound TCP** on the ports your stack exposes (for example **8002, 8004, 8008, 8009, 8010, 8012, 8013**).

After any `.env` / `.env.local` change:

```bash
npx expo start --clear
```

### 3. Android: Expo Go vs development build (required for push)

**Push is not registered in Expo Go on Android** for this app (Expo SDK 54; the code short-circuits Expo Go — see `registerTechnicianPushToken` in `src/services/pushNotifications.ts`). You must install a **development build** (the repo already depends on `expo-dev-client`).

Generate native projects when needed (first time or after native plugin / `app.json` changes):

```bash
cd wfmMobile
npx expo prebuild --platform android
```

If you prefer not to build locally, use **EAS** (install `eas-cli`, run `eas login` / `eas build:configure` once), then `eas build --profile development --platform android` and install the artifact on the device or emulator. The `development` profile is defined in `eas.json`.

### 4. Run on an Android emulator (push-capable)

1. In **Android Studio → Device Manager**, create or use a virtual device whose system image includes **Google Play** (not only “Google APIs” without Play Store if you hit FCM issues).
2. Start the emulator; confirm it appears in `adb devices`.
3. From `wfmMobile/`:

```bash
npm run android
```

Metro loads from your PC; the app talks to backends on the host via **`10.0.2.2`** by default.

### 5. Run on a physical Android device

1. Enable **Developer options** and **USB debugging** on the phone.
2. Connect USB (or [wireless debugging](https://developer.android.com/tools/adb)); run `adb devices` and approve the RSA prompt on the phone.
3. Ensure **`.env.local`** uses your PC’s LAN IP (from `ipconfig` on Windows, `ip addr` / `ifconfig` on Linux, etc.), as in `device.env.example`.
4. Phone and PC should be on the **same Wi‑Fi** (or routable network) so `EXPO_PUBLIC_NOTIFICATION_URL` is reachable.
5. From `wfmMobile/`:

```bash
npm run android:device
```

### 6. Log in and trigger a push

1. Use the **real** backend (not mock-only): `EXPO_PUBLIC_USE_MOCK` must not be `true`, and `EXPO_PUBLIC_DISABLE_PUSH` must not be `true`.
2. Log in as a **technician** (for example `tech@wfm.com` / `tech123` — see [Demo credentials](#demo-credentials)). Only the technician role registers a push token in `AuthContext`.
3. Accept the **notification permission** prompt. In dev, the console logs the Expo token; the backend stores it in PostgreSQL **`push_tokens`** via `POST /api/v1/notifications/push/register`.

Optional **repo-root** demo script (requires services such as **8002** and **8012**; uses technician `usr_tech_001` / `tech@wfm.com` — see script docstring):

```bash
# From wfmUnified/ (repo root), generic Expo push to the logged-in technician user
py -3 scripts/mobile_technician_push_demo.py --generic-push-only
```

You can also assign a task from a manager session to trigger `channels: ['in_app', 'push']` from the app or automation.

### 7. Common issues

| Symptom | What to check |
| ------- | ------------- |
| “Android push is not supported in Expo Go” | Install the dev build with `npm run android` / `android:device` or EAS `development` profile — not Expo Go. |
| Firebase / `FirebaseApp` / FCM errors | `google-services.json`, Play-enabled emulator image, [Expo FCM credentials](https://docs.expo.dev/push-notifications/fcm-credentials/). |
| No row in `push_tokens` | Logged-in user must be **technician**; backend reachable; not `EXPO_PUBLIC_DISABLE_PUSH=true`. |
| 401 on register | Valid JWT from `config_service`; restart app after fixing auth. |

---

## Phase 1: Push notifications (technicians)

Technicians can receive **task assignment** alerts via **Expo Push** while existing **in-app** notifications (PostgreSQL `notifications` table) stay unchanged. Managers/admins are not targeted for push in this phase.

### What the app does

1. After a **technician** logs in or restores a session (not in mock mode, not on web), the app requests notification permission, reads the **Expo push token**, and registers it with the backend.
2. `**POST /api/v1/notifications/push/register`** stores `**user_id**` and `**tenant_id**` from the JWT plus `**expo_push_token**`, `**platform**`, `**updated_at**` in PostgreSQL `**push_tokens**`.
3. When a task is **assigned** (`taskService.assignTask`), the client calls `**/api/v1/notifications/send`** with `**channels: ['in_app', 'push']**` so the assignee gets both the usual in-app row and an Expo push (if they have a registered token).

Implementation pointers:

- `src/services/pushNotifications.ts` — permission, token, register API
- `src/presentation/navigation/AuthContext.tsx` — runs registration for `role === 'technician'`, listens for token refresh
- `src/data/api/taskService.ts` — sends `task_assigned` on successful assign
- `app.json` — `expo-notifications` plugin; `**extra.eas.projectId**` is used for `getExpoPushTokenAsync`

### Environment variables (mobile `.env`)


| Variable                       | Purpose                                                              |
| ------------------------------ | -------------------------------------------------------------------- |
| `EXPO_PUBLIC_NOTIFICATION_URL` | Override notification service base URL (default uses host **:8012**) |
| `EXPO_PUBLIC_API_HOST`         | LAN IP for physical device testing                                   |
| `EXPO_PUBLIC_DISABLE_PUSH`     | Set to `true` to skip push registration (no permission prompt)       |


Restart Expo after changing `.env` (`npx expo start --clear`).

### Backend / Docker (reference)

- **Notification service** listens on **8012** (see `docker-compose.yml` and `apiClient.ts`).
- `**EXPO_PUSH_MOCK=true`** on the notification service skips calling Expo’s HTTP API but still writes `**push_delivery_logs**` (useful for local plumbing checks).
- **Process service** auto-assign can call `**/api/v1/notifications/send`** using `**X-Internal-Notifications-Key**`; it must match `**NOTIFICATION_INTERNAL_API_KEY**` on the notification service (Compose sets a dev default; change in production).

PostgreSQL tables: `**push_tokens**`, `**push_delivery_logs**`, plus existing `**notifications**` for in-app.

### Verify registration (curl)

Obtain a JWT (technician user) from `config_service` `/auth/login`, then:

```bash
curl -X POST http://localhost:8012/api/v1/notifications/push/register \
  -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"expo_push_token":"ExponentPushToken[xxxxxxxxxxxxxxxxxxxxxx]","platform":"ios"}'
```

Expect **200** and a row in PostgreSQL **`push_tokens`**. The app logs success from the notification client on register.

### Real push on Android (device or emulator)

Use a **development build**, not Expo Go on Android — see [Local system setup for Android push testing](#local-system-setup-for-android-push-testing). Use an emulator image **with Google Play** for FCM-backed Expo tokens, or a physical device with `google-services.json` matching your Firebase project. Ensure the app can reach **`EXPO_PUBLIC_NOTIFICATION_URL`** (default host + `:8012`, or your LAN IP in `.env.local` on a phone).

---

## Debugging

### React Native Debugger

1. Start the app with `npx expo start`
2. Press `j` in the terminal to open the JavaScript debugger
3. Or shake your device / press `Ctrl+M` (Android) / `Cmd+D` (iOS) to open the dev menu
4. Select "Debug Remote JS" for Chrome DevTools debugging

### Expo Dev Tools

```bash
# Start with verbose logging
npx expo start --dev-client

# Clear all caches if something is stale
npx expo start --clear
```

### Common Debug Commands

```bash
# Check TypeScript errors without building
npx tsc --noEmit

# Reset Metro bundler cache
npx expo start --clear

# View connected devices
adb devices           # Android
xcrun simctl list     # iOS
```

### Network Debugging

If the app can't connect to backends:

1. Verify backend is running: `curl http://localhost:8002/health`
2. Check your LAN IP is correct in `.env`
3. Ensure phone and computer are on the **same network**
4. On Android emulator, `10.0.2.2` automatically maps to host `localhost`
5. Check firewall isn't blocking the ports (8002, 8008-8013)

### Viewing Logs

The app falls back to mock data when APIs are unreachable. To see which path is taken, open the JavaScript debugger (`j` key) and watch the console for network errors or `console.warn` messages.

---

## Running via Web Browser

Expo supports running the app as a web application:

```bash
npx expo start --web
```

This opens the app at `http://localhost:8081` in your default browser. Not all native features work (camera, secure store, etc.), but it's useful for quick UI testing of screens, navigation, and data flow.

---

## Building the APK (Android)

### Option A: EAS Build (Recommended — Cloud Build)

EAS (Expo Application Services) builds the APK on Expo's cloud infrastructure.

```bash
# 1. Install EAS CLI globally
npm install -g eas-cli

# 2. Login to your Expo account
eas login

# 3. Configure the project (one-time)
eas build:configure

# 4. Build APK for Android
eas build --platform android --profile preview
```

The `preview` profile produces an `.apk` file. Add this to `eas.json` if it doesn't exist:

```json
{
  "build": {
    "preview": {
      "distribution": "internal",
      "android": {
        "buildType": "apk"
      }
    },
    "production": {
      "android": {
        "buildType": "app-bundle"
      }
    }
  }
}
```

After the build completes (~5-15 min), EAS provides a download URL for the APK.

### Option B: Local Build (requires Android SDK)

```bash
# 1. Generate native Android project
npx expo prebuild --platform android

# 2. Build the APK using Gradle
cd android
./gradlew assembleRelease

# 3. APK will be at:
# android/app/build/outputs/apk/release/app-release.apk
```

### Option C: Expo Dev Build (for development testing)

```bash
# Creates a development build with dev tools included
eas build --platform android --profile development
```

---

## Building for iOS

### TestFlight Distribution

```bash
# Build for iOS (requires Apple Developer account)
eas build --platform ios --profile production

# Submit to App Store / TestFlight
eas submit --platform ios
```

### iOS Simulator Build

```bash
eas build --platform ios --profile preview
# This creates a .tar.gz for simulator testing
```

---

## Deploying the APK

### Direct Install (USB / File Transfer)

```bash
# Via ADB (USB connected)
adb install path/to/wfmMobile.apk

# Via ADB (wireless — device IP known)
adb connect 192.168.1.50:5555
adb install path/to/wfmMobile.apk
```

### Internal Distribution (Team Testing)

1. **EAS Internal Distribution**: After building with `--profile preview`, share the download link with testers
2. **Firebase App Distribution**: Upload the APK to Firebase console for organized beta testing
3. **Direct Share**: Send the `.apk` file via email, Slack, or cloud storage — users enable "Install from unknown sources" on their Android device

### Google Play Store (Production)

```bash
# 1. Build an AAB (Android App Bundle) for Play Store
eas build --platform android --profile production

# 2. Submit to Google Play
eas submit --platform android

# Or manually upload the .aab file to Google Play Console:
# https://play.google.com/console
```

### Over-the-Air Updates (OTA)

For JavaScript-only changes (no native module additions), push updates without rebuilding:

```bash
# Push an OTA update to all users
eas update --branch production --message "Bug fix for task status"
```

Users receive the update next time they open the app — no APK reinstall needed.

---

## Demo Credentials

When backend is down, the app uses mock authentication. These credentials work with both real backend and mock:


| Role           | Email / Username          | Password     | What You See                          |
| -------------- | ------------------------- | ------------ | ------------------------------------- |
| **Admin**      | `admin@wfm.com` / `admin` | `admin123`   | Users + Vendors + All Tasks + Profile |
| **Manager**    | `manager@wfm.com`         | `manager123` | Team Management + All Tasks + Profile |
| **Technician** | `tech@wfm.com`            | `tech123`    | My Tasks + Unassigned + Profile       |


On the login screen, tap **"Demo credentials"** at the bottom to auto-fill.

All seeded technicians from PostgreSQL can also log in to mobile:

- Run from repo root: `./scripts/seed-postgres.sh` (or `SEED_FORCE=true ./scripts/seed-postgres.sh` for reset)
- Credentials file is exported to `docs/seeded-technician-credentials.csv`
- Default password for all seeded technicians: `tech123` (override with `SEEDED_TECHNICIAN_PASSWORD`)

To test task-assignment push for a specific seeded technician ID:

```bash
py -3 scripts/e2e_task_assign_push_check.py --base http://127.0.0.1 --technician-id <technician_id_from_csv>
```

---

## Project Structure

```
wfmMobile/
├── App.tsx                 # Root: AuthProvider → RootNavigator
├── index.ts                # Entry point (gesture handler + registerRootComponent)
├── app.json                # Expo config (icons, splash, permissions, bundle ID)
├── package.json            # Dependencies and scripts
├── tsconfig.json           # TypeScript strict mode
├── babel.config.js         # Babel with expo preset
├── .env                    # API URLs (create this — not committed)
└── src/
    ├── domain/             # Business entities + repository interfaces
    ├── data/               # API services, mock services, repository impls
    └── presentation/       # Screens, navigation, contexts
```

### Key Dependencies


| Package                     | Purpose                                        |
| --------------------------- | ---------------------------------------------- |
| expo ~54.0                  | Managed workflow runtime                       |
| react-native 0.81           | UI framework                                   |
| @react-navigation           | Stack + tab navigation with role-based routing |
| axios                       | HTTP client for all backend API calls          |
| expo-secure-store           | Secure JWT token storage                       |
| expo-image-picker           | Camera + gallery photo/video picker            |
| expo-document-picker        | PDF, Word, Excel, any file picker              |
| expo-av                     | Audio recording                                |
| expo-camera                 | Camera access                                  |
| expo-location               | Geolocation (installed, future use)            |
| @react-native-async-storage | Offline cache + mutation queue                 |


---

## Troubleshooting


| Problem                                | Solution                                                             |
| -------------------------------------- | -------------------------------------------------------------------- |
| `expo start` hangs                     | Run `npx expo start --clear` to reset cache                          |
| Can't connect to backend from phone    | Verify LAN IP in `.env`, same Wi-Fi network, ports not blocked       |
| Android emulator network timeout       | Use `10.0.2.2` as host (default), not `localhost`                    |
| "Module not found" error               | Run `npm install` then `npx expo start --clear`                      |
| TypeScript errors                      | Run `npx tsc --noEmit` to check; all should pass                     |
| Camera/audio not working on web        | Native features require a real device or emulator                    |
| Mock data showing instead of real data | Backend services not running; start them with `docker compose up -d` |
| Login fails with 401                   | Verify credentials; try `admin` / `admin123` for real backend        |
| APK build fails                        | Run `eas build:configure` first; ensure `eas.json` exists            |
| OTA update not applying                | Updates apply on next cold start; kill and reopen the app            |
| Android push not working in Expo Go    | Expected: use `npm run android` / `android:device` or EAS `development` build; see [Local system setup for Android push testing](#local-system-setup-for-android-push-testing) |


