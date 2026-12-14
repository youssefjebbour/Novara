$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
  & docker compose -p novara-ms -f compose.yml stop
  if ($LASTEXITCODE -ne 0) { throw 'Stop failed' }
} finally { Pop-Location }
