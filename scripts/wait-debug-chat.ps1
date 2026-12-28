param(
    [string]$Commit = 'HEAD',
    [string]$Branch = 'debug-chat'
)

$ErrorActionPreference = 'Stop'
$repo = 'Ivproduction-dev/Neocatroid'
$api = "https://api.github.com/repos/$repo"
$sha = git -C "$PSScriptRoot/.." rev-parse --verify --end-of-options "${Commit}^{commit}"
if ($LASTEXITCODE -ne 0) { throw "Unknown commit: $Commit" }

$headers = @{ Accept = 'application/vnd.github+json' }
$token = $env:GH_TOKEN ?? $env:GITHUB_TOKEN
if ($token) { $headers.Authorization = "Bearer $token" }
$interval = if ($token) { 15 } else { 150 }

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
    $infrastructure = $false
    $runnerLost = 'The runner has lost communication with the server|The runner did not connect|Failed to provision.*runner'
    foreach ($job in $jobs) {
        if ($job.conclusion -in 'success', 'skipped') { continue }
        $failed = $job.steps | Where-Object { $_.conclusion -in 'failure', 'timed_out' }
        [Console]::Error.WriteLine("$($job.name): $($failed.name -join ', ') ($($job.conclusion))")
        if ($job.check_run_url) {
            $checkId = ($job.check_run_url -split '/')[-1]
            try {
                foreach ($annotation in (Get-Api "check-runs/$checkId/annotations?per_page=100")) {
                    if ($annotation.message -match $runnerLost) { $infrastructure = $true }
                }
            } catch {
                [Console]::Error.WriteLine('Check annotations unavailable.')
            }
        }
        if (!$token -and (Get-Command gh -ErrorAction SilentlyContinue)) {
            $log = gh run view $run.id --repo $repo --job $job.id --log-failed
            if ($LASTEXITCODE -eq 0 -and $log) {
                if (($log -join "`n") -match $runnerLost) { $infrastructure = $true }
                Show-LogTail $log
                continue
            }
        }
        try {
            $log = Invoke-RestMethod -Uri "$api/actions/jobs/$($job.id)/logs" -Headers $headers -TimeoutSec 60
            if ($log -is [byte[]]) { $log = [Text.Encoding]::UTF8.GetString($log) }
            if ($log -match $runnerLost) { $infrastructure = $true }
            Show-LogTail ($log -split '\r?\n')
        } catch {
            [Console]::Error.WriteLine('Job log unavailable. Set GH_TOKEN with Actions read access or sign in with gh.')
        }
    }
    return $infrastructure
}

$branchName = [Uri]::EscapeDataString($Branch)
$pending = [Collections.Generic.List[string]]::new()
$pending.Add('build-debug-chat.yml')
$pending.Add('unit-tests.yml')
$discoveryDeadline = [DateTime]::UtcNow.AddMinutes(5)
$deadline = [DateTime]::UtcNow.AddHours(8)
$failedChecks = $false
$incompleteChecks = $false
while ($pending.Count -gt 0) {
    foreach ($workflow in @($pending.ToArray())) {
        $query = "actions/workflows/$workflow/runs?branch=$branchName&event=push&head_sha=$sha&per_page=1"
        $run = (Get-Api $query).workflow_runs | Select-Object -First 1
        if (!$run) {
            if ([DateTime]::UtcNow -ge $discoveryDeadline) { throw "No push run for $workflow on $Branch at $sha" }
            continue
        }
        if ($run.head_sha -ne $sha) { throw "Unexpected commit for $workflow" }
        if ($run.status -ne 'completed') { continue }
        $pending.Remove($workflow) | Out-Null
        switch ($run.conclusion) {
            'success' { "success $($run.html_url)" }
            'cancelled' {
                "inconclusive cancelled $($run.html_url)"
                $incompleteChecks = $true
            }
            default {
                $infrastructure = $false
                try { $infrastructure = Show-Failure $run } catch { [Console]::Error.WriteLine($_.Exception.Message) }
                if ($infrastructure) {
                    "inconclusive runner lost $($run.html_url)"
                    $incompleteChecks = $true
                } else {
                    "failed $($run.conclusion) $($run.html_url)"
                    $failedChecks = $true
                }
            }
        }
    }
    if ($pending.Count -eq 0) { break }
    if ([DateTime]::UtcNow -ge $deadline) { throw "Timed out waiting for $($pending -join ', ')" }
    Start-Sleep -Seconds $interval
}
if ($failedChecks) { exit 1 }
if ($incompleteChecks) { exit 2 }
exit 0
