# Reset all vision demo photos for fiber feasibility tasks (clean slate for mobile testing)
# Usage: .\scripts\reset-vision-demo-photos.ps1
# Optional: $env:WFM_BASE_URL = "http://localhost:8080"

$ErrorActionPreference = "Stop"
$BaseUrl = if ($env:WFM_BASE_URL) { $env:WFM_BASE_URL } else { "http://localhost:8080" }

$DemoTaskIds = @(
    "5dfff63611e7a5390b75a50f",   # Step 1 Site Survey
    "21d8e9246765f02cfb02c525",   # Step 2 Drop Fiber
    "7ff4f6e53261782ba341ff25"    # Step 3 ONT Install (primary demo)
)

Write-Host "Logging in..." -ForegroundColor Cyan
$login = Invoke-RestMethod -Uri "$BaseUrl/auth/login" -Method Post `
    -Body '{"username":"jordan.hayes@wfm.local","password":"tech123"}' `
    -ContentType "application/json"
$headers = @{ Authorization = "Bearer $($login.access_token)" }

$total = 0
foreach ($taskId in $DemoTaskIds) {
    try {
        $result = Invoke-RestMethod -Uri "$BaseUrl/api/v1/vision/tasks/$taskId/photos" `
            -Method Delete -Headers $headers
        $count = [int]$result.deletedCount
        $total += $count
        Write-Host "  $taskId -> deleted $count photo(s)" -ForegroundColor Green
    } catch {
        Write-Warning "  $taskId -> $($_.Exception.Message)"
    }
}

Write-Host "`nDone. Removed $total photo(s) across demo tasks." -ForegroundColor Green
Write-Host "Reload the ONT Install task on mobile to see empty photo slots."
