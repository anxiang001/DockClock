[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [uri]$BaseUrl,

    [AllowEmptyString()]
    [string]$Notes = '',

    [string]$OutputDirectory
)

$ErrorActionPreference = 'Stop'

if (-not $BaseUrl.IsAbsoluteUri -or $BaseUrl.Scheme -ne 'https' -or
    -not $BaseUrl.Host -or $BaseUrl.UserInfo -or $BaseUrl.Query -or $BaseUrl.Fragment) {
    throw 'BaseUrl must be an absolute HTTPS directory URL without credentials, a query, or a fragment.'
}
if ($Notes.Length -gt 2500) {
    throw 'Notes must be at most 2500 characters.'
}

$projectDirectory = Split-Path -Parent $PSScriptRoot
$releaseDirectory = Join-Path $projectDirectory 'app/build/outputs/apk/release'
$metadataPath = Join-Path $releaseDirectory 'output-metadata.json'
if (-not (Test-Path -LiteralPath $metadataPath -PathType Leaf)) {
    throw 'Build the signed release before packaging an update.'
}

$metadata = Get-Content -LiteralPath $metadataPath -Raw -Encoding UTF8 | ConvertFrom-Json
if ($metadata.applicationId -ne 'app.dockclock' -or $metadata.variantName -ne 'release' -or
    $metadata.artifactType.type -ne 'APK' -or @($metadata.elements).Count -ne 1) {
    throw 'Expected one DockClock release APK in output-metadata.json.'
}

$release = $metadata.elements[0]
$versionName = [string]$release.versionName
$versionCode = [long]$release.versionCode
$outputFile = [string]$release.outputFile
if ($versionCode -lt 1 -or $versionCode -gt [int]::MaxValue -or
    $versionName -notmatch '\A[A-Za-z0-9][A-Za-z0-9._+\-]{0,39}\z') {
    throw 'The release metadata has an invalid version.'
}
if ($release.type -ne 'SINGLE' -or @($release.filters).Count -ne 0 -or
    $outputFile -notmatch '\A[A-Za-z0-9][A-Za-z0-9._\-]*\.apk\z' -or
    $outputFile -like '*-unsigned.apk') {
    throw 'Expected a signed, universal release APK.'
}
$sourceApk = Join-Path $releaseDirectory $outputFile
if (-not (Test-Path -LiteralPath $sourceApk -PathType Leaf)) {
    throw "Release APK from the build metadata was not found: $outputFile"
}

if (-not $OutputDirectory) {
    $OutputDirectory = Join-Path $projectDirectory 'app/build/update-feed'
}
$outputPath = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputDirectory)
[System.IO.Directory]::CreateDirectory($outputPath) | Out-Null

$baseDirectory = [uri]($BaseUrl.AbsoluteUri.TrimEnd('/') + '/')
$apkName = "DockClock-$versionName.apk"
$manifestUrl = [uri]::new($baseDirectory, 'latest.json').AbsoluteUri
$apkUrl = [uri]::new($baseDirectory, [uri]::EscapeDataString($apkName)).AbsoluteUri
$manifest = [ordered]@{
    versionCode = $versionCode
    versionName = $versionName
    notes = $Notes
    releaseUrl = $apkUrl
}

$stagedApk = Join-Path $outputPath $apkName
$stagedManifest = Join-Path $outputPath 'latest.json'
$temporarySuffix = ".$([guid]::NewGuid().ToString('N')).tmp"
$temporaryApk = $stagedApk + $temporarySuffix
$temporaryManifest = $stagedManifest + $temporarySuffix
try {
    Copy-Item -LiteralPath $sourceApk -Destination $temporaryApk
    $json = ($manifest | ConvertTo-Json) + [Environment]::NewLine
    [System.IO.File]::WriteAllText($temporaryManifest, $json, [System.Text.UTF8Encoding]::new($false))
    Move-Item -LiteralPath $temporaryApk -Destination $stagedApk -Force
    Move-Item -LiteralPath $temporaryManifest -Destination $stagedManifest -Force
} finally {
    Remove-Item -LiteralPath $temporaryApk, $temporaryManifest -ErrorAction SilentlyContinue
}

[pscustomobject]@{
    VersionName = $versionName
    VersionCode = $versionCode
    ApkPath = $stagedApk
    ManifestPath = $stagedManifest
    UpdateFeedUrl = $manifestUrl
    DownloadUrl = $apkUrl
}
