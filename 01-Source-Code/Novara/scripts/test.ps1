$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
  & "$PSScriptRoot/build.ps1"
  & python scripts/prepare-test-env.py
  if ($LASTEXITCODE -ne 0) { throw 'Test environment setup failed' }
  & python scripts/prepare-assistant-db.py --test
  if ($LASTEXITCODE -ne 0) { throw 'Assistant database upgrade failed' }
  & docker compose --env-file .env.test -p novara-ms-test -f compose.test.yml up -d --wait --wait-timeout 300
  if ($LASTEXITCODE -ne 0) { throw 'Test stack startup failed' }
  & python -m unittest discover -s tests -p api_integration.py -v
  if ($LASTEXITCODE -ne 0) { throw 'Distributed integration tests failed' }
  & python -m unittest discover -s tests -p runtime_recovery.py -v
  if ($LASTEXITCODE -ne 0) { throw 'Process recovery and persistence tests failed' }
  & python -m unittest discover -s tests -p assistant_integration.py -v
  if ($LASTEXITCODE -ne 0) { throw 'Assistant integration tests failed' }
  & python -m unittest discover -s tests -p assistant_recovery.py -v
  if ($LASTEXITCODE -ne 0) { throw 'Assistant recovery tests failed' }
  & python -m unittest discover -s tests -p service_boundaries.py -v
  if ($LASTEXITCODE -ne 0) { throw 'Independent service boundary tests failed' }
  & python scripts/seed-demo.py --test
  if ($LASTEXITCODE -ne 0) { throw 'Browser test fixtures failed' }
  $entry = Get-Content .env.test | Where-Object { $_.StartsWith('DEMO_PASSWORD=') }
  $env:DEMO_PASSWORD = $entry.Substring('DEMO_PASSWORD='.Length)
  & npx playwright test
  if ($LASTEXITCODE -ne 0) { throw 'Browser tests failed' }
} finally {
  Remove-Item Env:DEMO_PASSWORD -ErrorAction SilentlyContinue
  Pop-Location
}
