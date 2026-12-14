param([switch]$Build)
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
  & "$PSScriptRoot/init-env.ps1"
  if ($Build) { & "$PSScriptRoot/build.ps1" }
  & python scripts/prepare-assistant-db.py
  if ($LASTEXITCODE -ne 0) { throw 'Assistant database upgrade failed' }
  & docker compose -p novara-ms -f compose.yml -f compose.local-build.yml up -d --wait --wait-timeout 300
  if ($LASTEXITCODE -ne 0) { throw 'Startup failed; inspect docker compose -p novara-ms -f compose.yml logs' }
  $ports = @{ STOREFRONT_PORT = '15174'; ADMIN_PORT = '15175'; GATEWAY_PORT = '18080' }
  foreach ($line in Get-Content -LiteralPath '.env') {
    if ($line -match '^(STOREFRONT_PORT|ADMIN_PORT|GATEWAY_PORT)=(\d+)\s*$') {
      $ports[$Matches[1]] = $Matches[2]
    }
  }
  Write-Host "Storefront: http://localhost:$($ports.STOREFRONT_PORT) | Admin: http://localhost:$($ports.ADMIN_PORT) | Gateway: http://localhost:$($ports.GATEWAY_PORT)"
} finally { Pop-Location }
