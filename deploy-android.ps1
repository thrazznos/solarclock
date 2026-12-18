[CmdletBinding(SupportsShouldProcess = $true)]
param(
    [string]$DeviceSerial,
    [switch]$BuildOnly
)

$ErrorActionPreference = 'Stop'
$repositoryRoot = $PSScriptRoot
$androidRoot = Join-Path $repositoryRoot 'android'
$gradleWrapper = Join-Path $androidRoot 'gradlew.bat'
$apkPath = Join-Path $androidRoot 'app\build\outputs\apk\debug\app-debug.apk'

function Get-CompatibleJavaHome {
    $candidates = @()
    if ($env:JAVA_HOME) {
        $candidates += $env:JAVA_HOME
    }

    $javaRoots = @(
        (Join-Path $env:USERPROFILE '.jdks'),
        (Join-Path $env:ProgramFiles 'Java'),
        (Join-Path $env:ProgramFiles 'Android\Android Studio\jbr')
    )
    foreach ($root in $javaRoots) {
        if (Test-Path -LiteralPath (Join-Path $root 'bin\java.exe')) {
            $candidates += $root
        } elseif (Test-Path -LiteralPath $root -PathType Container) {
            $candidates += Get-ChildItem -LiteralPath $root -Directory |
                Sort-Object Name -Descending |
                Select-Object -ExpandProperty FullName
        }
    }

    foreach ($candidate in ($candidates | Select-Object -Unique)) {
        $java = Join-Path $candidate 'bin\java.exe'
        $releaseFile = Join-Path $candidate 'release'
        if (-not (Test-Path -LiteralPath $java) -or -not (Test-Path -LiteralPath $releaseFile)) {
            continue
        }

        $versionLine = Get-Content -LiteralPath $releaseFile |
            Where-Object { $_ -match '^JAVA_VERSION=' } |
            Select-Object -First 1
        if ($versionLine -match '^JAVA_VERSION="(?<version>[^"]+)"') {
            $versionParts = $Matches.version.Split('.')
            $major = [int]$versionParts[0]
            if ($major -eq 1 -and $versionParts.Count -gt 1) {
                $major = [int]$versionParts[1]
            }
            if ($major -ge 17 -and $major -le 21) { return $candidate }
        }
    }

    throw 'A compatible JDK (17–21) was not found. Set JAVA_HOME to a supported JDK.'
}

function Get-AndroidAdb {
    $sdkCandidates = @()
    if ($env:ANDROID_SDK_ROOT) {
        $sdkCandidates += $env:ANDROID_SDK_ROOT
    }
    if ($env:ANDROID_HOME) {
        $sdkCandidates += $env:ANDROID_HOME
    }
    if ($env:LOCALAPPDATA) {
        $sdkCandidates += Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    }

    foreach ($sdk in ($sdkCandidates | Select-Object -Unique)) {
        $adb = Join-Path $sdk 'platform-tools\adb.exe'
        if (Test-Path -LiteralPath $adb) {
            return $adb
        }
    }

    throw 'Android SDK platform-tools were not found. Set ANDROID_SDK_ROOT to your SDK directory.'
}

if (-not (Test-Path -LiteralPath $gradleWrapper)) {
    throw "Gradle wrapper not found: $gradleWrapper"
}

$javaHome = Get-CompatibleJavaHome
$env:JAVA_HOME = $javaHome
$env:Path = "$(Join-Path $javaHome 'bin');$env:Path"

$adb = $null
$targetDevice = $null
if (-not $BuildOnly) {
    $adb = Get-AndroidAdb
    $deviceOutput = & $adb devices
    if ($LASTEXITCODE -ne 0) {
        throw 'Unable to query Android devices with adb.'
    }

    $devices = @(
        foreach ($line in $deviceOutput) {
            if ($line -match '^\s*(?<serial>\S+)\s+(?<state>\S+)') {
                [PSCustomObject]@{
                    Serial = $Matches.serial
                    State = $Matches.state
                }
            }
        }
    )
    $availableDevices = @($devices | Where-Object { $_.State -eq 'device' })

    if ($DeviceSerial) {
        $targetDevice = $availableDevices |
            Where-Object { $_.Serial -eq $DeviceSerial } |
            Select-Object -First 1
        if (-not $targetDevice) {
            throw "Device '$DeviceSerial' is not connected and authorized. Check USB debugging and adb devices."
        }
    } elseif ($availableDevices.Count -eq 1) {
        $targetDevice = $availableDevices[0]
    } elseif ($availableDevices.Count -gt 1) {
        $serials = ($availableDevices | ForEach-Object { $_.Serial }) -join ', '
        throw "Multiple Android devices are connected ($serials). Specify -DeviceSerial."
    } else {
        $unauthorized = @($devices | Where-Object { $_.State -eq 'unauthorized' })
        if ($unauthorized.Count -gt 0) {
            throw 'The Android device is unauthorized. Unlock it and accept the USB debugging prompt.'
        }
        throw 'No authorized Android device is connected.'
    }
}

Write-Host "Building Android debug APK with JDK at $javaHome"
Push-Location $androidRoot
try {
    & $gradleWrapper ':app:assembleDebug' '--console=plain'
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle build failed with exit code $LASTEXITCODE."
    }
} finally {
    Pop-Location
}

if (-not (Test-Path -LiteralPath $apkPath)) {
    throw "Build completed but APK was not found: $apkPath"
}

Write-Host "APK ready: $apkPath"
if ($BuildOnly) {
    return
}

if ($PSCmdlet.ShouldProcess($targetDevice.Serial, "Install $apkPath")) {
    Write-Host "Installing on device $($targetDevice.Serial)"
    & $adb '-s' $targetDevice.Serial 'install' '-r' $apkPath
    if ($LASTEXITCODE -ne 0) {
        throw "APK installation failed with exit code $LASTEXITCODE."
    }

    Write-Host 'Build and install completed.'
} else {
    Write-Host 'Build completed; installation skipped.'
}
