$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
  & "$PSScriptRoot/init-env.ps1"
  & mvn -B -gs backend/maven-settings.xml -s backend/maven-settings.xml -f backend/pom.xml verify
  if ($LASTEXITCODE -ne 0) { throw 'Backend verification failed' }
  & npm ci
  if ($LASTEXITCODE -ne 0) { throw 'Frontend dependency installation failed' }
  & npm run build
  if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed' }
  & docker compose -p novara-ms -f compose.yml -f compose.local-build.yml build
  if ($LASTEXITCODE -ne 0) { throw 'Container build failed' }
} finally { Pop-Location }
