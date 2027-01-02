<#
.SYNOPSIS
    Fetches prebuilt arm64-v8a librime.so (+ required runtime .so deps), rime_api.h,
    and slim rime-ice (double_pinyin_flypy + rime_ice) into the KevInput project.
.DESCRIPTION
    Downloads the latest arm64-v8a Release APK from osfans/trime (or fcitx5-android-plugin-rime),
    extracts lib/arm64-v8a/librime.so and its non-system DT_NEEDED dependencies into
    app/src/main/jniLibs/arm64-v8a/, downloads rime_api.h into app/src/main/cpp/include/,
    and pulls slim rime-ice assets into app/src/main/assets/rime/ without overwriting
    default.custom.yaml.
#>
[CmdletBinding()]
param(
    [switch]$Force
)

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $PSScriptRoot
$JniLibsDir = Join-Path $RepoRoot "app\src\main\jniLibs\arm64-v8a"
$CppIncludeDir = Join-Path $RepoRoot "app\src\main\cpp\include"
$AssetsRimeDir = Join-Path $RepoRoot "app\src\main\assets\rime"
$TempDir = Join-Path $env:TEMP "kev_input_rime_deps"

New-Item -ItemType Directory -Force -Path $JniLibsDir, $CppIncludeDir, $AssetsRimeDir, $TempDir | Out-Null

$Headers = @{ "User-Agent" = "KevInput-Builder" }

function Download-File($Url, $Dest) {
    Write-Host "Downloading $Url -> $Dest"
    Invoke-WebRequest -Uri $Url -OutFile $Dest -Headers $Headers -UseBasicParsing
}

# Pin to Trime v3.3.13 and its matching librime commit: Trime v3.3.14+ builds
# librime_jni.so with -fvisibility=hidden and --exclude-libs,ALL, which hides
# rime_get_api and breaks linking against libkev_rime_jni.so.
$LibRimeCommit = "56737cd29a4d393a104a2098ece3697aa2810465"
$TrimeTag = "v3.3.13"
$TrimeApkName = "com.osfans.trime-v3.3.13-0-gb5cad1a4-arm64-v8a-release.apk"
$TrimeApkUrl = "https://github.com/osfans/trime/releases/download/$TrimeTag/$TrimeApkName"

# 1. Fetch rime_api.h from upstream rime/librime
$RimeHeaderPath = Join-Path $CppIncludeDir "rime_api.h"
if ($Force -or -not (Test-Path $RimeHeaderPath)) {
    Download-File "https://raw.githubusercontent.com/rime/librime/$LibRimeCommit/src/rime_api.h" $RimeHeaderPath
} else {
    Write-Host "rime_api.h already exists; skipping (use -Force to re-download)."
}

# 2. Fetch standalone arm64-v8a librime_jni.so (contains statically linked librime + rime-lua + opencc) from osfans/trime
$LibRimePath = Join-Path $JniLibsDir "librime_jni.so"
if ($Force -or -not (Test-Path $LibRimePath)) {
    $ApkZip = Join-Path $TempDir "rime_source.zip"
    $ExtractDir = Join-Path $TempDir "apk_extracted"
    if (Test-Path $ExtractDir) { Remove-Item -Recurse -Force $ExtractDir }
    # Remove any stale librime.so from previous runs
    Remove-Item -Force -ErrorAction SilentlyContinue (Join-Path $JniLibsDir "librime.so")

    Download-File $TrimeApkUrl $ApkZip
    Expand-Archive -Path $ApkZip -DestinationPath $ExtractDir -Force

    $ArmDir = Join-Path $ExtractDir "lib\arm64-v8a"
    $SrcLib = Join-Path $ArmDir "librime_jni.so"
    if (-not (Test-Path $SrcLib)) {
        throw "librime_jni.so not found in $TrimeApkName"
    }

    $ReadElf = Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\ndk\*\toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-readelf.exe" -ErrorAction SilentlyContinue | Select-Object -Last 1

    # Copy librime_jni.so and any non-system DT_NEEDED dependencies present in the APK
    $Queue = [System.Collections.Generic.Queue[string]]::new()
    $Visited = [System.Collections.Generic.HashSet[string]]::new()
    $Queue.Enqueue("librime_jni.so")
    [void]$Visited.Add("librime_jni.so")

    while ($Queue.Count -gt 0) {
        $LibName = $Queue.Dequeue()
        $SrcPath = Join-Path $ArmDir $LibName
        if (-not (Test-Path $SrcPath)) { continue }
        Copy-Item -Path $SrcPath -Destination (Join-Path $JniLibsDir $LibName) -Force
        Write-Host "Installed jniLib: $LibName"

        if ($null -ne $ReadElf) {
            $Lines = & $ReadElf.FullName -d $SrcPath
            foreach ($Line in $Lines) {
                if ($Line -match "Shared library: \[([^\]]+)\]") {
                    $Dep = $Matches[1]
                    if (-not $Visited.Contains($Dep) -and (Test-Path (Join-Path $ArmDir $Dep))) {
                        [void]$Visited.Add($Dep)
                        $Queue.Enqueue($Dep)
                    }
                }
            }
        }
    }
} else {
    Write-Host "librime_jni.so already exists; skipping (use -Force to re-download)."
}

# 3. Fetch slim rime-ice (double_pinyin_flypy + rime_ice)
$FlypySchema = Join-Path $AssetsRimeDir "double_pinyin_flypy.schema.yaml"
if ($Force -or -not (Test-Path $FlypySchema)) {
    $RimeIceZip = Join-Path $TempDir "rime-ice.zip"
    $RimeIceExtract = Join-Path $TempDir "rime_ice_extracted"
    if (Test-Path $RimeIceExtract) { Remove-Item -Recurse -Force $RimeIceExtract }

    Download-File "https://github.com/iDvel/rime-ice/archive/refs/heads/main.zip" $RimeIceZip
    Expand-Archive -Path $RimeIceZip -DestinationPath $RimeIceExtract -Force
    $SrcRoot = Join-Path $RimeIceExtract "rime-ice-main"

    $KeepFiles = @(
        "default.yaml",
        "rime.lua",
        "double_pinyin.schema.yaml",
        "double_pinyin_flypy.schema.yaml",
        "double_pinyin_mspy.schema.yaml",
        "double_pinyin_sogou.schema.yaml",
        "double_pinyin_abc.schema.yaml",
        "double_pinyin_jiajia.schema.yaml",
        "double_pinyin_ziguang.schema.yaml",
        "rime_ice.schema.yaml",
        "rime_ice.dict.yaml",
        "melt_eng.schema.yaml",
        "melt_eng.dict.yaml",
        "radical_pinyin.schema.yaml",
        "radical_pinyin.dict.yaml",
        "symbols_v.yaml",
        "symbols_caps_v.yaml",
        "custom_phrase.txt"
    )

    foreach ($F in $KeepFiles) {
        $Src = Join-Path $SrcRoot $F
        if (Test-Path $Src) {
            Copy-Item -Path $Src -Destination (Join-Path $AssetsRimeDir $F) -Force
        }
    }

    $KeepDirs = @("cn_dicts", "en_dicts", "opencc", "lua")
    foreach ($D in $KeepDirs) {
        $Src = Join-Path $SrcRoot $D
        if (Test-Path $Src) {
            $Dst = Join-Path $AssetsRimeDir $D
            if (Test-Path $Dst) { Remove-Item -Recurse -Force $Dst }
            Copy-Item -Path $Src -Destination $Dst -Recurse -Force
        }
    }

    Write-Host "Installed slim rime-ice assets to $AssetsRimeDir (preserved default.custom.yaml)."
} else {
    Write-Host "rime-ice assets already exist; skipping (use -Force to re-download)."
}

Write-Host "Done! All Rime native libraries and assets are ready."
