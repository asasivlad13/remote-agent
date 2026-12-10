param(
    [switch]$Installer
)

$ErrorActionPreference = "Stop"

function Assert-NativeSuccess {
    param([string]$Step)

    if ($LASTEXITCODE -ne 0) {
        throw "$Step failed with exit code $LASTEXITCODE"
    }
}

$root = Split-Path -Parent $PSScriptRoot

Push-Location $root

try {
    Write-Host "`n=== CHECKING RUNNING PROCESSES ===" -ForegroundColor Cyan

    $running = @(
        Get-CimInstance Win32_Process |
            Where-Object {
                $_.Name -eq "agent-desktop.exe" -or (
                    $_.Name -in @("java.exe", "javaw.exe") -and
                    $_.CommandLine -match 'remote-agent(?:-1\.0-SNAPSHOT)?\.jar|com\.agent\.AgentApplication'
                )
            }
    )

    if ($running.Count -gt 0) {
        throw "Exit Desktop Agent completely before building"
    }

    Write-Host "`n=== CHECKING BUILD ENVIRONMENT ===" -ForegroundColor Cyan

    $maven = Join-Path $env:MAVEN_HOME "bin\mvn.cmd"
    $java = Join-Path $env:JAVA_HOME "bin\java.exe"

    foreach ($path in @($maven, $java)) {
        if (!(Test-Path -LiteralPath $path -PathType Leaf)) {
            throw "Build tool not found: $path"
        }
    }

    $locks = @(
        "agent-desktop/package-lock.json",
        "agent-desktop/src-tauri/Cargo.lock"
    )

    foreach ($path in $locks) {
        git ls-files --error-unmatch -- $path
        Assert-NativeSuccess "Dependency lock verification"
    }

    git diff --exit-code HEAD -- $locks
    Assert-NativeSuccess "Dependency lock integrity"

    $tauri = Join-Path $root "agent-desktop\src-tauri"
    $resources = Join-Path $tauri "resources"
    $release = Join-Path $tauri "target\release"

    $resourceJar = Join-Path $resources "agent\remote-agent-1.0-SNAPSHOT.jar"

    $requiredResources = @(
        "java\jre\bin\java.exe",
        "java\jre\lib\modules",
        "java\jre\release",
        "gstreamer\bin\gst-launch-1.0.exe",
        "gstreamer\bin\gst-inspect-1.0.exe",
        "gstreamer\libexec\gstreamer-1.0\gst-plugin-scanner.exe"
    )

    foreach ($relative in $requiredResources) {
        $path = Join-Path $resources $relative

        if (!(Test-Path -LiteralPath $path -PathType Leaf)) {
            throw "Missing bundled resource: $path"
        }

        Write-Host "VERIFIED: $relative"
    }

    Write-Host "`n=== BUILDING JAVA AGENT ===" -ForegroundColor Cyan

    & $maven clean package
    Assert-NativeSuccess "Maven build"

    $sourceJar = Join-Path $root "target\remote-agent-1.0-SNAPSHOT.jar"

    New-Item -ItemType Directory `
        -Path (Split-Path -Parent $resourceJar) `
        -Force | Out-Null

    Copy-Item -LiteralPath $sourceJar -Destination $resourceJar -Force

    $sourceHash = (Get-FileHash $sourceJar -Algorithm SHA256).Hash

    if ((Get-FileHash $resourceJar -Algorithm SHA256).Hash -ne $sourceHash) {
        throw "Resource JAR checksum mismatch"
    }

    Write-Host "`n=== INSTALLING LOCKED FRONTEND DEPENDENCIES ===" -ForegroundColor Cyan

    Push-Location (Join-Path $root "agent-desktop")

    try {
        npm.cmd ci
        Assert-NativeSuccess "npm ci"

        Write-Host "`n=== RUST REGRESSION TESTS ===" -ForegroundColor Cyan

        Push-Location $tauri

        try {
            cargo test --locked --lib
            Assert-NativeSuccess "Rust tests"
        } finally {
            Pop-Location
        }

        Write-Host "`n=== BUILDING DESKTOP AGENT ===" -ForegroundColor Cyan

        if ($Installer) {
            $nsisDir = Join-Path $release "bundle\nsis"

            if (Test-Path -LiteralPath $nsisDir) {
                $backup = Join-Path `
                    "$env:USERPROFILE\Desktop\RemoDesk-Backups" `
                    ("nsis-" + [Guid]::NewGuid().ToString("N"))

                New-Item -ItemType Directory -Path $backup -Force | Out-Null

                Move-Item -LiteralPath $nsisDir -Destination $backup
            }

            npm.cmd run tauri -- build --bundles nsis -- --locked
        } else {
            npm.cmd run tauri -- build --no-bundle -- --locked
        }

        Assert-NativeSuccess "Tauri build"
    } finally {
        Pop-Location
    }

    Write-Host "`n=== VERIFYING RELEASE RESOURCES ===" -ForegroundColor Cyan

    $mappings = @(
        @{
            Source = (Join-Path $resources "java\jre")
            Destination = (Join-Path $release "java")
        },
        @{
            Source = (Join-Path $resources "gstreamer")
            Destination = (Join-Path $release "gstreamer")
        }
    )

    $inventory = @(
        foreach ($mapping in $mappings) {
            $files = @(
                Get-ChildItem -LiteralPath $mapping.Source -Recurse -File
            )

            foreach ($file in $files) {
                $relative = $file.FullName.Substring(
                    $mapping.Source.Length + 1
                )

                $destination = Join-Path $mapping.Destination $relative

                if (!(Test-Path -LiteralPath $destination -PathType Leaf)) {
                    throw "Missing release resource: $destination"
                }

                $expected = (
                    Get-FileHash $file.FullName -Algorithm SHA256
                ).Hash

                $actual = (
                    Get-FileHash $destination -Algorithm SHA256
                ).Hash

                if ($actual -ne $expected) {
                    throw "Release resource checksum mismatch: $relative"
                }

                [PSCustomObject]@{
                    Path = $destination.Substring($release.Length + 1)
                    Size = $file.Length
                    SHA256 = $actual
                }
            }

            Write-Host "VERIFIED $($files.Count) files: $($mapping.Destination)"
        }

        foreach ($relative in @("agent\remote-agent.jar", "agent-desktop.exe")) {
            $path = Join-Path $release $relative

            [PSCustomObject]@{
                Path = $relative
                Size = (Get-Item -LiteralPath $path).Length
                SHA256 = (Get-FileHash $path -Algorithm SHA256).Hash
            }
        }
    )

    $releaseJar = Join-Path $release "agent\remote-agent.jar"

    if ((Get-FileHash $releaseJar -Algorithm SHA256).Hash -ne $sourceHash) {
        throw "Release JAR checksum mismatch"
    }

    $inventory |
        Sort-Object Path |
        ConvertTo-Json -Depth 4 |
        Set-Content `
            -LiteralPath (Join-Path $release "build-resource-manifest.json") `
            -Encoding UTF8

    Write-Host "Verified release files: $($inventory.Count)"

    if ($Installer) {
        Write-Host "`n=== NSIS INSTALLER ===" -ForegroundColor Cyan

        $installers = @(
            Get-ChildItem `
                (Join-Path $release "bundle\nsis") `
                -Filter "*-setup.exe" -File
        )

        if ($installers.Count -ne 1) {
            throw "Expected exactly one new NSIS installer"
        }

        $installers |
            Select-Object FullName, Length, LastWriteTime |
            Format-List

        Write-Host "`n=== NSIS RESOURCE MANIFEST ===" -ForegroundColor Cyan

        & (Join-Path $PSScriptRoot "New-NsisResourceManifest.ps1") `
            -ReleaseDirectory $release `
            -InstallerPath $installers[0].FullName

        Get-FileHash $installers[0].FullName -Algorithm SHA256 |
            Format-List
    }

    Write-Host "`n=== FINAL LOCK FILE VERIFICATION ===" -ForegroundColor Cyan

    git diff --exit-code HEAD -- $locks
    Assert-NativeSuccess "Dependency lock integrity"

    git diff --check
    Assert-NativeSuccess "Git diff check"

    git status --short

    Write-Host "`nWINDOWS BUILD VERIFIED" -ForegroundColor Green
} finally {
    Pop-Location
}