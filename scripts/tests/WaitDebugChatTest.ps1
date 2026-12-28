$ErrorActionPreference = 'Stop'
$global:WaitChatTestState = @{ Sha = 'a' * 40; Requests = @{}; Scenario = '' }

function git {
    $global:LASTEXITCODE = 0
    $global:WaitChatTestState.Sha
}

function Start-Sleep { param($Seconds) }

function gh {
    $global:LASTEXITCODE = 0
    if ($global:WaitChatTestState.Scenario -eq 'runner lost') {
        'The runner has lost communication with the server.'
    } else {
        'Execution failed for task testDebugChatDebugUnitTest'
    }
}

function Invoke-RestMethod {
    param($Uri, $Headers, $TimeoutSec, $MaximumRetryCount, $RetryIntervalSec)
    if ($Uri -match '/workflows/(build-debug-chat.yml|unit-tests.yml)/runs\?') {
        $workflow = $Matches[1]
        $global:WaitChatTestState.Requests[$workflow] = 1 + $global:WaitChatTestState.Requests[$workflow]
        $status = 'completed'
        $conclusion = 'success'
        if ($workflow -eq 'unit-tests.yml' -and $global:WaitChatTestState.Requests[$workflow] -eq 1) {
            $status = 'in_progress'
            $conclusion = $null
        } elseif ($workflow -eq 'unit-tests.yml' -and $global:WaitChatTestState.Scenario -eq 'unit failure') {
            $conclusion = 'failure'
        } elseif ($workflow -eq 'build-debug-chat.yml') {
            switch ($global:WaitChatTestState.Scenario) {
                'cancelled' { $conclusion = 'cancelled' }
                'runner lost' { $conclusion = 'failure' }
            }
        }
        return @{ workflow_runs = @(@{
            id = 42
            run_attempt = 1
            head_sha = $global:WaitChatTestState.Sha
            status = $status
            conclusion = $conclusion
            html_url = "https://github.com/Ivproduction-dev/Neocatroid/actions/runs/42"
        }) }
    }
    if ($Uri -match '/attempts/1/jobs$') {
        return @{ jobs = @(@{
            id = 7
            name = 'verification'
            conclusion = 'failure'
            check_run_url = 'https://api.github.com/repos/Ivproduction-dev/Neocatroid/check-runs/8'
            steps = @(@{ name = 'verify'; conclusion = 'failure' })
        }) }
    }
    if ($Uri -match '/annotations\?') {
        if ($global:WaitChatTestState.Scenario -eq 'runner lost') {
            return @(@{ message = 'The runner has lost communication with the server.' })
        }
        return @()
    }
    if ($Uri -match '/jobs/7/logs$') { return gh }
    throw "Unexpected request: $Uri"
}

foreach ($case in @(
    @{ Name = 'success'; Code = 0 },
    @{ Name = 'unit failure'; Code = 1 },
    @{ Name = 'cancelled'; Code = 2 },
    @{ Name = 'runner lost'; Code = 2 }
)) {
    $global:WaitChatTestState.Scenario = $case.Name
    $global:WaitChatTestState.Requests = @{}

    $output = & "$PSScriptRoot/../wait-debug-chat.ps1" -Commit HEAD -Branch debug-chat
    $code = $LASTEXITCODE

    if ($code -ne $case.Code) { throw "$($case.Name): expected exit $($case.Code), got $code" }
    if ($global:WaitChatTestState.Requests['unit-tests.yml'] -ne 2) { throw "$($case.Name): did not wait for unit tests" }
    if ($global:WaitChatTestState.Requests['build-debug-chat.yml'] -ne 1) { throw "$($case.Name): repeated completed build" }
    "$($case.Name): passed"
}
Remove-Variable WaitChatTestState -Scope Global
$global:LASTEXITCODE = 0
