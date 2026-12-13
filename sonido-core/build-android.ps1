param(
    [switch]$Release,
    [string[]]$Abis = @("x86_64", "arm64-v8a"),
    [string]$AndroidAppDir = "$PSScriptRoot\..\android\app\src\main"
)

$ErrorActionPreference = "Stop"

$abiToTarget = @{
    "arm64-v8a"   = "aarch64-linux-android"
    "armeabi-v7a" = "armv7-linux-androideabi"
    "x86"         = "i686-linux-android"
    "x86_64"      = "x86_64-linux-android"
}

$vcvars = "C:\Program Files (x86)\Microsoft Visual Studio\2022\BuildTools\VC\Auxiliary\Build\vcvars64.bat"
$profileDir = if ($Release) { "release" } else { "debug" }
$releaseFlag = if ($Release) { "--release" } else { "" }

Push-Location $PSScriptRoot
try {
    $firstSo = $null
    foreach ($abi in $Abis) {
        $target = $abiToTarget[$abi]
        if (-not $target) {
            throw "Unknown ABI: $abi"
        }
        Write-Host "Building sonido_core for $abi ($target) [$profileDir]..."
        cmd.exe /c "`"$vcvars`" >nul && cargo build --offline $releaseFlag --target $target"
        if ($LASTEXITCODE -ne 0) {
            throw "Cargo build failed for $target"
        }

        $soPath = Join-Path $PSScriptRoot "target\$target\$profileDir\libsonido_core.so"
        if (-not $firstSo) {
            $firstSo = $soPath
        }

        if (Test-Path $AndroidAppDir) {
            $jniDir = Join-Path $AndroidAppDir "jniLibs\$abi"
            New-Item -ItemType Directory -Force -Path $jniDir | Out-Null
            Copy-Item $soPath (Join-Path $jniDir "libsonido_core.so") -Force
        }
    }

    $bindgenExe = Join-Path $PSScriptRoot "target\debug\uniffi-bindgen.exe"
    if (-not (Test-Path $bindgenExe)) {
        cmd.exe /c "`"$vcvars`" >nul && cargo build --offline --bin uniffi-bindgen"
        if ($LASTEXITCODE -ne 0) {
            throw "Failed building uniffi-bindgen"
        }
    }

    # Build host DLL so uniffi-bindgen always sees unstripped metadata symbols
    cmd.exe /c "`"$vcvars`" >nul && cargo build --offline --lib"
    if ($LASTEXITCODE -ne 0) {
        throw "Failed building host sonido_core library for UniFFI bindings"
    }
    $hostLib = Join-Path $PSScriptRoot "target\debug\sonido_core.dll"

    $bindingsOut = Join-Path $PSScriptRoot "bindings\kotlin"
    $env:CARGO_NET_OFFLINE = "true"
    & $bindgenExe generate --library $hostLib --language kotlin --out-dir $bindingsOut --no-format
    if ($LASTEXITCODE -ne 0) {
        throw "uniffi-bindgen failed"
    }

    if (Test-Path $AndroidAppDir) {
        $ktTarget = Join-Path $AndroidAppDir "java\uniffi\sonido_core"
        New-Item -ItemType Directory -Force -Path $ktTarget | Out-Null
        Copy-Item -Force (Join-Path $bindingsOut "uniffi\sonido_core\sonido_core.kt") (Join-Path $ktTarget "sonido_core.kt")
    }

    Write-Host "Done! Built ABIs: $($Abis -join ', ')"
}
finally {
    Pop-Location
}
