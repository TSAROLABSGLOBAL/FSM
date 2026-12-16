# Vision API smoke test - WFM-FIBR-2025-0008 / Task 3 (ONT Install)
# Run from repo root: .\scripts\test-vision-api.ps1

$ErrorActionPreference = "Stop"
$BaseUrl = if ($env:WFM_BASE_URL) { $env:WFM_BASE_URL } else { "http://localhost:8080" }
$OntTaskId = "7ff4f6e53261782ba341ff25"
# GPS must be within 500m of task location from WFM DB (seeded Chicago coords for order 0008).
$GpsLat = 41.944
$GpsLng = -87.694
$RepoRoot = Split-Path $PSScriptRoot -Parent
$SampleImage = Join-Path $RepoRoot "AIVision\assets\Images\CPS or CX Battery details.jpeg"

function Write-Step($msg) { Write-Host "`n=== $msg ===" -ForegroundColor Cyan }

Write-Step "1. Health (no auth)"
$health = Invoke-RestMethod -Uri "$BaseUrl/api/v1/vision/health"
$health | ConvertTo-Json -Depth 5
if ($health.status -ne "healthy") { throw "Health check failed" }

Write-Step "2. Login"
$login = Invoke-RestMethod -Uri "$BaseUrl/auth/login" -Method Post `
    -Body '{"username":"jordan.hayes@wfm.local","password":"tech123"}' `
    -ContentType "application/json"
$token = $login.access_token
Write-Host "Logged in as $($login.user.username)"

Write-Step "3. Validation profile (Task 3 - ONT Install)"
$headers = @{ Authorization = "Bearer $token" }
$profile = Invoke-RestMethod -Uri "$BaseUrl/api/v1/vision/tasks/$OntTaskId/validation-profile" -Headers $headers
Write-Host "Task: $($profile.taskName) | Status: $($profile.taskStatus)"
Write-Host "Required photos: $($profile.requiredPhotos.Count) | Rules: $($profile.validationRules.Count)"
$profile.requiredPhotos | ForEach-Object { Write-Host "  Slot $($_.photoSlot): $($_.photoType) - $($_.label)" }

Write-Step "4. Assigned inventory"
$inv = Invoke-RestMethod -Uri "$BaseUrl/api/v1/vision/tasks/$OntTaskId/assigned-inventory" -Headers $headers
$inv | ConvertTo-Json -Depth 6
if ($inv.assignedResources[0].serialNumber -ne "41444") { throw "Expected ONT serial 41444" }

Write-Step "5. Upload photo slot 1 (ONT serial label)"
if (-not (Test-Path -LiteralPath $SampleImage)) { throw "Sample image not found: $SampleImage" }

$listBefore = Invoke-RestMethod -Uri "$BaseUrl/api/v1/vision/tasks/$OntTaskId/photos" -Headers $headers
if ($listBefore.count -gt 0) {
    Write-Host "Replacing existing slot 1 photo for fresh upload + validate demo"
}
$uploadJson = curl.exe -s -X POST "$BaseUrl/api/v1/vision/tasks/$OntTaskId/photos" `
    -H "Authorization: Bearer $token" `
    -F "file=@$SampleImage" `
    -F "photoSlot=1" `
    -F "photoType=ONT_SERIAL_LABEL" `
    -F "gpsLat=$GpsLat" `
    -F "gpsLng=$GpsLng"
$upload = $uploadJson | ConvertFrom-Json
if ($upload.type -and $upload.title) { throw "Upload failed: $uploadJson" }
$upload | ConvertTo-Json -Depth 5
if ($upload.photoType -ne "ONT_SERIAL_LABEL") { throw "Unexpected photoType" }

Write-Step "6. List uploaded photos"
$list = Invoke-RestMethod -Uri "$BaseUrl/api/v1/vision/tasks/$OntTaskId/photos" -Headers $headers
$list | ConvertTo-Json -Depth 5
if ($list.count -lt 1) { throw "Expected at least 1 photo" }

Write-Step "7. Download photo content"
$photoId = $upload.id
$contentPath = Join-Path $env:TEMP "vision-test-$photoId.jpg"
curl.exe -s -H "Authorization: Bearer $token" -o $contentPath "$BaseUrl/api/v1/vision/photos/$photoId/content"
$bytes = (Get-Item -LiteralPath $contentPath).Length
Write-Host "Saved to $contentPath ($bytes bytes)"
if ($bytes -lt 1000) { throw "Downloaded file too small" }

Write-Step "8. Validate ONT serial label photo"
$validateJson = curl.exe -s -X POST "$BaseUrl/api/v1/vision/photos/$($upload.id)/validate" `
    -H "Authorization: Bearer $token"
$validate = $validateJson | ConvertFrom-Json
$validate | ConvertTo-Json -Depth 5
if (-not $validate.pass) { throw "Expected PASS for ONT serial label validation: $validateJson" }
if ($validate.extractedValue -ne "41444") { throw "Expected extracted serial 41444" }

Write-Step "9. Evaluate task (all evidence groups)"
$evaluateJson = curl.exe -s -X POST "$BaseUrl/api/v1/vision/tasks/$OntTaskId/evaluate" `
    -H "Authorization: Bearer $token"
$evaluate = $evaluateJson | ConvertFrom-Json
$evaluate | ConvertTo-Json -Depth 8
if ($evaluate.status -eq 500 -or $evaluate.title) { throw "Evaluate failed: $evaluateJson" }
Write-Host "canComplete=$($evaluate.canComplete) pass=$($evaluate.pass) - $($evaluate.message)"

Write-Host "`nAll vision smoke tests passed." -ForegroundColor Green
