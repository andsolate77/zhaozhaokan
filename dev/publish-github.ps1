param(
    [string]$Version = '0.1.0',
    [string]$Repo = 'zhaozhaokan'
)

# Publish a new version to GitHub Releases.
# Credentials are read at runtime from Git Credential Manager (never stored in this file):
#   printf "protocol=https\nhost=github.com\n" | git credential fill
# Requires a token with the "repo" scope (GCM already stores one on this machine).
$ErrorActionPreference = 'Continue' # git emits harmless CRLF warnings on stderr
$root = Split-Path -Parent $PSScriptRoot
$apk = Join-Path $root "dist/zhaozhaokan-v$Version.apk"
$tag = "v$Version"

$cred = ("protocol=https`nhost=github.com`n" | & git credential fill 2>&1 | Out-String)
$token = (($cred -split "`r?`n" | Where-Object { $_ -match '^password=' } | Select-Object -First 1) -replace '^password=', '').Trim()
if (-not $token) { throw 'No GitHub credential found. Run: git credential approve, or gh auth login' }
$h = @{ Authorization = 'Bearer ' + $token; 'User-Agent' = 'zhaozhaokan'; Accept = 'application/vnd.github+json' }
$me = Invoke-RestMethod -Uri 'https://api.github.com/user' -Headers $h -TimeoutSec 30
$owner = $me.login
$base = "https://api.github.com/repos/$owner/$Repo"
Write-Host "GitHub user: $owner ; repo: $owner/$Repo"

# Make sure the in-app updater points at the right owner.
$checker = Join-Path $root 'src/com/zhaoju/player/UpdateChecker.java'
$src = Get-Content $checker -Raw -Encoding UTF8
$src2 = $src -replace 'GITHUB_OWNER = "[^"]*"', ('GITHUB_OWNER = "' + $owner + '"')
$src2 = $src2 -replace 'GITHUB_REPO = "[^"]*"', ('GITHUB_REPO = "' + $Repo + '"')
if ($src2 -ne $src) {
    # UTF-8 without BOM: javac rejects a BOM as an illegal character.
    [System.IO.File]::WriteAllText($checker, $src2, (New-Object System.Text.UTF8Encoding($false)))
}

# Rebuild the APK (build.ps1 also signs it).
& powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'build.ps1')
if (-not (Test-Path $apk)) { throw "APK not found: $apk" }

# Commit and push source + tag.
& git -C $root add -A *> $null
$dirty = & git -C $root status --porcelain
if ($dirty) { & git -C $root commit -m ("Release " + $tag) *> $null }
$tagExists = & git -C $root tag -l $tag
if (-not $tagExists) { & git -C $root tag -a $tag -m $tag *> $null }
& git -C $root push -u origin main *> $null
& git -C $root push origin $tag *> $null

# Create (or reuse) the release. Retry the lookup: a transient timeout must not be
# mistaken for "release does not exist" (POST would then fail with already_exists).
$rel = $null
for ($try = 0; $try -lt 3 -and $null -eq $rel; $try++) {
    try {
        $rel = Invoke-RestMethod -Uri "$base/releases/tags/$tag" -Headers $h -TimeoutSec 30
    } catch {
        if ($try -lt 2) { Start-Sleep -Seconds 2 }
    }
}
if ($null -ne $rel) {
    Write-Host "Reusing existing release $tag"
} else {
    $body = @{ tag_name = $tag; name = "$tag zhaozhaokan"; body = "Release $tag"; draft = $false; prerelease = $false } | ConvertTo-Json
    try {
        $rel = Invoke-RestMethod -Method Post -Uri "$base/releases" -Headers $h -Body $body -ContentType 'application/json' -TimeoutSec 40
        Write-Host "Created release $tag"
    } catch {
        $rel = Invoke-RestMethod -Uri "$base/releases/tags/$tag" -Headers $h -TimeoutSec 30
        Write-Host "Reusing existing release $tag"
    }
}

# Replace the APK asset if it already exists.
$assets = Invoke-RestMethod -Uri "$base/releases/$($rel.id)/assets" -Headers $h -TimeoutSec 30
foreach ($a in $assets) {
    if ($a.name -eq "zhaozhaokan-v$Version.apk") {
        Invoke-RestMethod -Method Delete -Uri "$base/releases/assets/$($a.id)" -Headers $h -TimeoutSec 30 *> $null
    }
}
$up = @{ Authorization = 'Bearer ' + $token; 'User-Agent' = 'zhaozhaokan'; Accept = 'application/vnd.github+json'; 'Content-Type' = 'application/vnd.android.package-archive' }
$asset = Invoke-RestMethod -Method Post -Uri "https://uploads.github.com/repos/$owner/$Repo/releases/$($rel.id)/assets?name=zhaozhaokan-v$Version.apk" -Headers $up -InFile $apk -TimeoutSec 180
Write-Host "Uploaded: $($asset.browser_download_url)"
Write-Host "Release: https://github.com/$owner/$Repo/releases/tag/$tag"
