[CmdletBinding()]
param(
    [string]$BaseUri = 'http://localhost:8090',
    [int]$RequestCount = 10
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$composeFile = Join-Path $PSScriptRoot 'compose.yml'
$expectedNodes = @(
    'gateweave-engine-1',
    'gateweave-engine-2'
)

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    throw 'Docker is not installed or is not available in PATH'
}

if ($RequestCount -lt 2) {
    throw 'RequestCount must be at least 2'
}

function Invoke-Compose {
    param(
        [Parameter(Mandatory)]
        [string[]]$Arguments
    )

    & docker compose --file $composeFile @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "docker compose failed: $($Arguments -join ' ')"
    }
}

function Wait-GatewayEntry {
    $deadline = [DateTimeOffset]::UtcNow.AddSeconds(30)

    while ([DateTimeOffset]::UtcNow -lt $deadline) {
        try {
            $response = Invoke-WebRequest -Uri "$BaseUri/health" -TimeoutSec 2
            if ($response.StatusCode -eq 200 -and $response.Content.Trim() -eq 'ok') {
                return
            }
        } catch {
            Start-Sleep -Milliseconds 500
        }
    }

    throw "Gateway entry did not become ready within 30 seconds: $BaseUri"
}

function Invoke-GatewayProbe {
    param(
        [Parameter(Mandatory)]
        [int]$Index,
        [string]$RequestId
    )

    $headers = @{}
    if ($RequestId) {
        $headers['X-Request-Id'] = $RequestId
    }

    $response = Invoke-WebRequest `
        -Uri "$BaseUri/gateway/api?probe=$Index" `
        -Headers $headers `
        -TimeoutSec 10

    $body = $response.Content | ConvertFrom-Json

    if ($body.url -ne "/api?probe=$Index") {
        throw "Gateway prefix was not removed. Actual upstream URI: $($body.url)"
    }

    if (-not $body.headers.'X-Forwarded-For') {
        throw 'X-Forwarded-For was not forwarded to the upstream node'
    }

    $upstreamRequestId = [string](@($body.headers.'X-Request-Id')[0])
    $responseRequestId = [string](@($response.Headers.'X-Request-Id')[0])

    if (-not $upstreamRequestId) {
        throw 'The upstream node did not receive X-Request-Id'
    }

    if ($upstreamRequestId -ne $responseRequestId) {
        throw 'The upstream and response request identifiers are inconsistent'
    }

    if ($RequestId -and $upstreamRequestId -ne $RequestId) {
        throw "The provided request identifier was not preserved: $RequestId"
    }

    if (-not $RequestId -and $upstreamRequestId -notmatch '^[0-9a-f]{32}$') {
        throw "Nginx did not generate a valid request identifier: $upstreamRequestId"
    }

    return $body
}

Write-Output 'Validating Docker Compose configuration...'
Invoke-Compose -Arguments @('config', '--quiet')

Write-Output 'Starting Nginx and two simulated gateway nodes...'
Invoke-Compose -Arguments @('up', '--detach')

Wait-GatewayEntry

Write-Output 'Validating Nginx configuration...'
Invoke-Compose -Arguments @('exec', '-T', 'gateway-entry', 'nginx', '-t')

Write-Output 'Checking path rewriting, headers and load distribution...'
$observedNodes = [Collections.Generic.HashSet[string]]::new()

for ($index = 1; $index -le $RequestCount; $index++) {
    $requestId = if ($index -eq 1) { 'gateweave-verification-request' } else { '' }
    $probe = Invoke-GatewayProbe -Index $index -RequestId $requestId
    $null = $observedNodes.Add([string]$probe.name)
}

foreach ($expectedNode in $expectedNodes) {
    if (-not $observedNodes.Contains($expectedNode)) {
        throw "Load distribution did not reach node: $expectedNode"
    }
}

Write-Output "Observed gateway nodes: $($observedNodes -join ', ')"
Write-Output 'Stopping gateway-node-1 to verify passive failover...'

Invoke-Compose -Arguments @('stop', 'gateway-node-1')

try {
    for ($index = 1; $index -le 3; $index++) {
        $probe = Invoke-GatewayProbe -Index (100 + $index)
        if ($probe.name -ne 'gateweave-engine-2') {
            throw "Request reached an unexpected node during failover: $($probe.name)"
        }
    }

    Write-Output 'Passive failover succeeded.'
} finally {
    Write-Output 'Restoring gateway-node-1...'
    Invoke-Compose -Arguments @('start', 'gateway-node-1')
}

Write-Output 'Nginx load-balancing verification completed successfully.'
