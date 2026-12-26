param(
    [string]$Commit = 'HEAD',
    [string]$Branch = 'main'
)

$ErrorActionPreference = 'Stop'
$repo = 'Ivproduction-dev/Neocatroid'
$api = "https://api.github.com/repos/$repo"
$sha = git -C "$PSScriptRoot/.." rev-parse --verify --end-of-options "${Commit}^{commit}"
if ($LASTEXITCODE -ne 0) { throw "Unknown commit: $Commit" }

$headers = @{ Accept = 'application/vnd.github+json' }
$token = $env:GH_TOKEN ?? $env:GITHUB_TOKEN
if ($token) { $headers.Authorization = "Bearer $token" }
$interval = if ($token) { 15 } else { 75 }

function Get-Api($path) {
    Invoke-RestMethod -Uri "$api/$path" -Headers $headers -TimeoutSec 45 -MaximumRetryCount 3 -RetryIntervalSec 10
}

function Show-LogTail([string[]]$lines) {
    $errorLine = $lines | Select-String '##\[error\]' | Select-Object -Last 1
    if ($errorLine) { $lines = $lines[0..($errorLine.LineNumber - 1)] }
    if ($lines.Count -gt 30) {
        $lines[0..($lines.Count - 31)] |
            Select-String ' e: | error: |Execution failed for task|^\S+ > |^\S+ Caused by:' |
            Select-Object -Last 10 | ForEach-Object { [Console]::Error.WriteLine($_.Line) }
    }
    $lines | Select-Object -Last 30 | ForEach-Object { [Console]::Error.WriteLine($_) }
}

function Show-Failure($run) {
    $jobs = (Get-Api "actions/runs/$($run.id)/attempts/$($run.run_attempt)/jobs").jobs
    foreach ($job in $jobs) {
        if ($job.conclusion -in 'success', 'skipped') { continue }
        $failed = $job.steps | Where-Object { $_.conclusion -in 'failure', 'timed_out', 'cancelled' }
        [Console]::Error.WriteLine("$($job.name): $($failed.name -join ', ') ($($job.conclusion))")
        if (!$token -and (Get-Command gh -ErrorAction SilentlyContinue)) {
            $log = gh run view $run.id --repo $repo --job $job.id --log-failed
            if ($LASTEXITCODE -eq 0 -and $log) {
                Show-LogTail $log
                continue
            }
        }
        try {
            $log = Invoke-RestMethod -Uri "$api/actions/jobs/$($job.id)/logs" -Headers $headers -TimeoutSec 60
            if ($log -is [byte[]]) { $log = [Text.Encoding]::UTF8.GetString($log) }
            Show-LogTail ($log -split '\r?\n')
        } catch {
            [Console]::Error.WriteLine('Job log unavailable. Set GH_TOKEN with Actions read access or sign in with gh.')
            Get-Api "check-runs/$($job.id)/annotations" | ForEach-Object {
                $_ | Where-Object annotation_level -eq failure | ForEach-Object { [Console]::Error.WriteLine($_.message) }
            }
        }
    }
}

$branchName = [Uri]::EscapeDataString($Branch)
$query = "actions/workflows/build-debug-chat.yml/runs?branch=$branchName&event=push&head_sha=$sha&per_page=1"
$deadline = [DateTime]::UtcNow.AddMinutes(5)
while (!($run = (Get-Api $query).workflow_runs | Select-Object -First 1)) {
    if ([DateTime]::UtcNow -ge $deadline) { throw "No push run for $Branch at $sha" }
    Start-Sleep -Seconds 10
}
while ($run.status -ne 'completed') {
    Start-Sleep -Seconds $interval
    $run = Get-Api "actions/runs/$($run.id)"
}
if ($run.conclusion -eq 'success') {
    "success $($run.html_url)"
    exit 0
}
try { Show-Failure $run } catch { [Console]::Error.WriteLine($_.Exception.Message) }
"failed $($run.html_url)"
exit 1
