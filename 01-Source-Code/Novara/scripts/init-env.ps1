param([switch]$Test)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$target = Join-Path $root $(if ($Test) { '.env.test' } else { '.env' })
function New-Secret {
  $bytes = New-Object byte[] 32
  [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
  return [Convert]::ToHexString($bytes).ToLowerInvariant()
}
if (Test-Path -LiteralPath $target) {
  if (-not (Get-Content -LiteralPath $target | Where-Object { $_.StartsWith('ASSISTANT_DB_PASSWORD=') })) {
    Add-Content -LiteralPath $target -Value "`nASSISTANT_DB_PASSWORD=$(New-Secret)"
  }
  Write-Host "Existing environment retained: $target"
  return
}
$lines = foreach ($key in @('MYSQL_ROOT_PASSWORD','USER_DB_PASSWORD','PRODUCT_DB_PASSWORD','ORDER_DB_PASSWORD','ASSISTANT_DB_PASSWORD','JWT_SECRET','INTERNAL_TOKEN')) { "$key=$(New-Secret)" }
$offset = if ($Test) {10000} else {0}
$lines += "DEMO_PASSWORD=Nv-$(New-Secret)"
$lines += 'DEMO_SEED=true'
$lines += "GATEWAY_PORT=$(18080+$offset)"
$lines += "STOREFRONT_PORT=$(15174+$offset)"
$lines += "ADMIN_PORT=$(15175+$offset)"
$lines += "NACOS_PORT=$(18848+$offset)"
[IO.File]::WriteAllLines($target,$lines)
Write-Host "Generated isolated development credentials in $target. This file is ignored by Git."
