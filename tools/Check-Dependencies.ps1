$ErrorActionPreference = 'Stop'
$queries = @(
    @{ package = @{ ecosystem = 'NuGet'; name = 'RemoteViewing' }; version = '1.1.0' }
    @{ package = @{ ecosystem = 'NuGet'; name = 'InputSimulator' }; version = '1.0.4' }
    @{ package = @{ ecosystem = 'npm'; name = 'pako' }; version = '1.0.3' }
    @{ package = @{ ecosystem = 'npm'; name = '@novnc/novnc' }; version = '1.6.0' }
)
$body = @{ queries = $queries } | ConvertTo-Json -Depth 5
$response = Invoke-RestMethod https://api.osv.dev/v1/querybatch -Method Post -ContentType 'application/json' -Body $body -TimeoutSec 30
if (@($response.results).Count -ne $queries.Count) { throw 'Incomplete OSV result' }
$ids = @($response.results | ForEach-Object { $_.vulns } | Where-Object { $_ } | ForEach-Object { $_.id } | Sort-Object -Unique)
if ($ids.Count) { throw "Review OSV advisories: $($ids -join ', ')" }
Write-Output 'OSV returned no advisory IDs for the four checked coordinates.'
