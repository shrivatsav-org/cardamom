[CmdletBinding()]
param (
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$GradleArgs
)

$ErrorActionPreference = "Stop"

if (-not $GradleArgs -or $GradleArgs.Count -eq 0) {
    throw "Pass one or more Gradle tasks, for example: dist or assembleRelease."
}
if ([string]::IsNullOrWhiteSpace($env:KEYSTORE_BASE64)) {
    throw "KEYSTORE_BASE64 is missing. Run this script through Doppler, for example: doppler run -- powershell -File scripts/doppler-gradle.ps1 dist"
}

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$gradlew = Join-Path $repoRoot "gradlew.bat"
if (-not (Test-Path -LiteralPath $gradlew)) {
    throw "Gradle wrapper not found: $gradlew"
}

$tempKeystore = Join-Path ([System.IO.Path]::GetTempPath()) ("cardamom-" + [guid]::NewGuid().ToString("N") + ".jks")
$keystoreBytes = [Convert]::FromBase64String($env:KEYSTORE_BASE64)
$exitCode = 1

try {
    [System.IO.File]::WriteAllBytes($tempKeystore, $keystoreBytes)
    [Array]::Clear($keystoreBytes, 0, $keystoreBytes.Length)
    Remove-Item Env:KEYSTORE_BASE64 -ErrorAction SilentlyContinue
    $env:KEYSTORE_FILE = $tempKeystore

    Push-Location $repoRoot
    try {
        # Avoid persisting Doppler-injected signing credentials in a long-lived daemon
        # or Gradle's configuration cache.
        & $gradlew --no-daemon --no-configuration-cache @GradleArgs
        $exitCode = $LASTEXITCODE
    }
    finally {
        Pop-Location
    }
}
finally {
    [Array]::Clear($keystoreBytes, 0, $keystoreBytes.Length)
    Remove-Item -LiteralPath $tempKeystore -Force -ErrorAction SilentlyContinue
    Remove-Item Env:KEYSTORE_FILE -ErrorAction SilentlyContinue
}

exit $exitCode
