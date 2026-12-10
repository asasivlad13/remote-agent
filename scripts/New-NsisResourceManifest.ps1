param(
    [Parameter(Mandatory = $true)]
    [string]$ReleaseDirectory,

    [Parameter(Mandatory = $true)]
    [string]$InstallerPath
)

$ErrorActionPreference = "Stop"

$exe = Join-Path $ReleaseDirectory "agent-desktop.exe"
$manifestPath = Join-Path $ReleaseDirectory "build-resource-manifest.json"
$outputPath = Join-Path $ReleaseDirectory "installer-resource-manifest.json"

foreach ($path in @($exe, $InstallerPath)) {
    if ((Get-AuthenticodeSignature -FilePath $path).Status -ne "NotSigned") {
        throw "Signed binaries require separate payload verification"
    }
}

$manifest = ConvertFrom-Json -InputObject (
    Get-Content -LiteralPath $manifestPath -Raw -Encoding UTF8
)

$entries = @(
    $manifest |
        Where-Object { $_.Path -eq "agent-desktop.exe" }
)

if ($entries.Count -ne 1) {
    throw "Expected exactly one Desktop EXE manifest entry"
}

$entry = $entries[0]

$bytes = [IO.File]::ReadAllBytes($exe)

$sha = [Security.Cryptography.SHA256]::Create()

try {
    $originalHash = [BitConverter]::ToString(
        $sha.ComputeHash($bytes)
    ).Replace("-", "")

    if (
        $originalHash -ne $entry.SHA256 -or
        $bytes.Length -ne $entry.Size
    ) {
        throw "Original executable differs from build manifest"
    }

    $encoding = [Text.Encoding]::GetEncoding(28591)
    $binaryText = $encoding.GetString($bytes)

    $originalMarker = "__TAURI_BUNDLE_TYPE_VAR_UNK"
    $nsisMarker = "__TAURI_BUNDLE_TYPE_VAR_NSS"

    $offsets = @(
        [regex]::Matches($binaryText, $originalMarker) |
            ForEach-Object { $_.Index }
    )

    if ($offsets.Count -ne 1) {
        throw "Unexpected number of original Tauri bundle markers"
    }

    $replacement = [Text.Encoding]::ASCII.GetBytes($nsisMarker)

    [Array]::Copy(
        $replacement,
        0,
        $bytes,
        $offsets[0],
        $replacement.Length
    )

    $entry.SHA256 = [BitConverter]::ToString(
        $sha.ComputeHash($bytes)
    ).Replace("-", "")
} finally {
    $sha.Dispose()
}

$json = $manifest | ConvertTo-Json -Depth 4

[IO.File]::WriteAllText(
    $outputPath,
    $json,
    [Text.UTF8Encoding]::new($false)
)

Write-Host "Installer manifest entries: $($manifest.Count)"
Write-Host "Expected installed EXE SHA256: $($entry.SHA256)"
Write-Host "Installer manifest: $outputPath"
Write-Host "NSIS RESOURCE MANIFEST CREATED" -ForegroundColor Green