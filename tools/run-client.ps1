#requires -Version 5.1
<#
    Glory Forge 通用启动器（Windows / PowerShell 5.1+）

    由工程根目录的 run-client.bat 调用：
      1. 自动定位 JDK 21（参数、环境变量、PATH、常见安装目录、自动下载缓存）
      2. 处理中文/非 ASCII 路径：通过原地目录联接（junction）改用纯 ASCII 路径，
         避免 Gradle / JVM 的 @argfile 在非 ASCII 路径下解析失败
      3. 运行 ./gradlew runClient --no-configuration-cache
#>

# 注意：这里刻意不使用 param() / CmdletBinding。
# Windows PowerShell 5.1 的 -File 模式会把 "--xxx" 当作脚本参数名绑定，
# 而且遇到 "--" 分隔符时会直接报错；改用自动变量 $args 可以原样接收所有参数。
$Arguments = @($args)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

if ($null -eq $Arguments) { $Arguments = @() }

$ScriptDir = $PSScriptRoot
if (-not $ScriptDir) { $ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path }
$ProjectRoot = Split-Path -Parent $ScriptDir

# ---------------------------------------------------------------------------
# 参数解析（未识别的参数原样转交给 Gradle，例如 --offline / --info）
# ---------------------------------------------------------------------------
$JavaArg = $null
$NoDownload = $false
$DryRun = $false
$NoPause = $false
$ShowHelp = $false
$GradleArgs = New-Object 'System.Collections.Generic.List[string]'

$i = 0
while ($i -lt $Arguments.Count) {
    $a = $Arguments[$i]
    if ($a -eq '--') {
        $i++
        while ($i -lt $Arguments.Count) {
            $GradleArgs.Add($Arguments[$i])
            $i++
        }
        break
    }
    switch -Regex ($a) {
        '^(--help|-h|-\?)$' { $ShowHelp = $true }
        '^--java$' {
            if ($i + 1 -lt $Arguments.Count) {
                $i++
                $JavaArg = $Arguments[$i]
            } else {
                throw '--java 需要一个 JDK 21 目录或 java.exe 路径。'
            }
        }
        '^--java=(.+)$' { $JavaArg = $Matches[1] }
        '^--no-download$' { $NoDownload = $true }
        '^--dry-run$' { $DryRun = $true }
        '^--no-pause$' { $NoPause = $true }
        default { $GradleArgs.Add($a) }
    }
    $i++
}

# ---------------------------------------------------------------------------
# 工具函数
# ---------------------------------------------------------------------------
function Show-Usage {
    Write-Host ''
    Write-Host 'Glory Forge 通用启动器（NeoForge 1.21.1 开发客户端）' -ForegroundColor Cyan
    Write-Host ''
    Write-Host '用法:'
    Write-Host '  run-client.bat                         启动开发客户端'
    Write-Host '  run-client.bat --java <JDK21目录>      指定 JDK 21（也可指向 java.exe）'
    Write-Host '  run-client.bat --no-download           未找到 JDK 21 时不自动下载，直接退出'
    Write-Host '  run-client.bat --dry-run               只检查环境并打印计划，不启动游戏'
    Write-Host '  run-client.bat --no-pause              结束后不等待按键（自动化 / CI）'
    Write-Host '  run-client.bat -- <Gradle 参数...>     其余参数原样传给 Gradle，如 --offline --info'
    Write-Host '  run-client.bat --help                  显示本帮助'
    Write-Host ''
    Write-Host '环境变量:'
    Write-Host '  GLORY_JAVA_HOME   优先使用的 JDK 21 目录'
    Write-Host '  GLORY_JDK_URL     自定义 JDK 21 下载地址（zip）'
    Write-Host '  GLORY_NO_PAUSE=1  等同于 --no-pause'
    Write-Host ''
    Write-Host '说明:'
    Write-Host '  - 优先顺序: --java > GLORY_JAVA_HOME > JAVA_HOME > PATH > 常见安装目录 > 自动下载'
    Write-Host '  - 未安装 JDK 21 时，默认从华为云镜像下载 OpenJDK 21 到 %PUBLIC%\GloryForge\jdk-21'
    Write-Host '  - 工程路径 / Gradle 缓存路径包含中文时，会自动在 %PUBLIC%\GloryForge 下建立 ASCII 联接'
    Write-Host ''
}

function Test-Ascii([string]$Text) {
    return ($Text -notmatch '[^\x00-\x7F]')
}

function Get-StableHash([string]$Text) {
    $sha = [System.Security.Cryptography.SHA256]::Create()
    try {
        $bytes = $sha.ComputeHash([System.Text.Encoding]::UTF8.GetBytes($Text.ToLowerInvariant()))
        return (($bytes[0..3] | ForEach-Object { $_.ToString('x2') }) -join '')
    } finally {
        $sha.Dispose()
    }
}

function Get-WorkRoot {
    $candidates = New-Object 'System.Collections.Generic.List[string]'
    if ($env:PUBLIC) { $candidates.Add((Join-Path $env:PUBLIC 'GloryForge')) }
    if ($env:ProgramData) { $candidates.Add((Join-Path $env:ProgramData 'GloryForge')) }
    if ($env:SystemDrive) { $candidates.Add((Join-Path ($env:SystemDrive + '\') 'GloryForge')) }
    $candidates.Add((Join-Path ([System.IO.Path]::GetTempPath()) 'GloryForge'))

    foreach ($dir in $candidates) {
        if (-not $dir -or -not (Test-Ascii $dir)) { continue }
        try {
            if (-not (Test-Path -LiteralPath $dir)) {
                New-Item -ItemType Directory -Path $dir -Force -ErrorAction Stop | Out-Null
            }
            $probe = Join-Path $dir ('.write-test-' + [Guid]::NewGuid().ToString('N'))
            [System.IO.File]::WriteAllText($probe, 'ok')
            Remove-Item -LiteralPath $probe -Force -ErrorAction SilentlyContinue
            return $dir
        } catch { }
    }
    throw '找不到可写入的纯 ASCII 缓存目录（已尝试 Public、ProgramData、系统盘根目录和临时目录）。'
}

function Ensure-Junction([string]$LinkPath, [string]$TargetPath) {
    if (Test-Path -LiteralPath $LinkPath) {
        $item = Get-Item -LiteralPath $LinkPath -Force
        if (($item.Attributes -band [System.IO.FileAttributes]::ReparsePoint) -ne 0) { return $true }
        return $false
    }
    $parent = Split-Path -Parent $LinkPath
    if (-not (Test-Path -LiteralPath $parent)) {
        New-Item -ItemType Directory -Path $parent -Force | Out-Null
    }
    try {
        New-Item -ItemType Junction -Path $LinkPath -Target $TargetPath -ErrorAction Stop | Out-Null
        return $true
    } catch {
        $null = & cmd.exe /c ('mklink /J "' + $LinkPath + '" "' + $TargetPath + '"') 2>&1
        if ($LASTEXITCODE -eq 0 -and (Test-Path -LiteralPath $LinkPath)) { return $true }
        return $false
    }
}

function Resolve-GradleUserHome([string]$WorkRoot) {
    $current = $env:GRADLE_USER_HOME
    if (-not $current -or -not $current.Trim()) {
        $current = Join-Path $env:USERPROFILE '.gradle'
    }
    $current = $current.Trim().Trim('"')
    if (Test-Ascii $current) { return $current }

    $link = Join-Path $WorkRoot ('gradle-home-' + (Get-StableHash $current))
    if (Test-Path -LiteralPath $current) {
        if (Ensure-Junction $link $current) { return $link }
    }
    if (-not (Test-Path -LiteralPath $link)) {
        New-Item -ItemType Directory -Path $link -Force | Out-Null
    }
    return $link
}

function Get-JdkMajorFromHome([string]$HomeDir) {
    if (-not $HomeDir) { return $null }
    $exe = Join-Path $HomeDir 'bin\java.exe'
    if (-not (Test-Path -LiteralPath $exe -PathType Leaf)) { return $null }

    $release = Join-Path $HomeDir 'release'
    if (Test-Path -LiteralPath $release -PathType Leaf) {
        try {
            $text = [System.IO.File]::ReadAllText($release)
            $m = [regex]::Match($text, 'JAVA_VERSION="(\d+)')
            if ($m.Success) { return [int]$m.Groups[1].Value }
        } catch { }
    }

    try {
        $out = (& $exe -version 2>&1 | Out-String)
        $m = [regex]::Match($out, 'version "(\d+)')
        if ($m.Success) { return [int]$m.Groups[1].Value }
    } catch { }
    return $null
}

function Get-JdkInfoFromExe([string]$ExePath) {
    try {
        $out = (& $ExePath -XshowSettings:properties -version 2>&1 | Out-String)
        $major = $null
        $home = $null
        $m = [regex]::Match($out, '(?m)^\s*java\.specification\.version\s*=\s*(\d+)')
        if ($m.Success) { $major = [int]$m.Groups[1].Value }
        $m = [regex]::Match($out, '(?m)^\s*java\.home\s*=\s*(.+?)\s*$')
        if ($m.Success) { $home = $m.Groups[1].Value.Trim() }
        if ($major -and $home) { return @{ Major = $major; Home = $home } }
    } catch { }
    return $null
}

function ConvertTo-JdkHome([string]$Path) {
    if (-not $Path) { return $null }
    $Path = $Path.Trim().Trim('"')
    if (-not $Path) { return $null }

    if (Test-Path -LiteralPath $Path -PathType Leaf) {
        $item = Get-Item -LiteralPath $Path
        if ($item.Name -ieq 'java.exe') {
            return (Split-Path -Parent (Split-Path -Parent $item.FullName))
        }
        return $null
    }
    if (Test-Path -LiteralPath $Path -PathType Container) {
        $full = (Get-Item -LiteralPath $Path).FullName
        if ((Split-Path -Leaf $full) -ieq 'bin' -and (Test-Path -LiteralPath (Join-Path $full 'java.exe'))) {
            return (Split-Path -Parent $full)
        }
        return $full
    }
    return $null
}

function Find-Jdk21([string]$Explicit, [string]$WorkRoot) {
    # 1. --java
    if ($Explicit) {
        $cand = ConvertTo-JdkHome $Explicit
        if ($cand -and (Get-JdkMajorFromHome $cand) -eq 21) { return $cand }
        $leaf = $Explicit.Trim().Trim('"')
        if (Test-Path -LiteralPath $leaf -PathType Leaf) {
            $info = Get-JdkInfoFromExe (Get-Item -LiteralPath $leaf).FullName
            if ($info -and $info.Major -eq 21 -and (Test-Path -LiteralPath (Join-Path $info.Home 'bin\java.exe'))) {
                return $info.Home
            }
        }
        throw "指定的 JDK 不是 Java 21 或路径无效: $Explicit"
    }

    $candidates = New-Object 'System.Collections.Generic.List[string]'

    # 2. 环境变量
    foreach ($name in @('GLORY_JAVA_HOME', 'JAVA_HOME')) {
        $value = [Environment]::GetEnvironmentVariable($name)
        if ($value) { $candidates.Add($value) }
    }

    # 3. PATH 中的 java.exe
    foreach ($cmd in @(Get-Command 'java.exe' -All -ErrorAction SilentlyContinue)) {
        if ($cmd -and $cmd.Source) {
            $info = Get-JdkInfoFromExe $cmd.Source
            if ($info -and $info.Major -eq 21 -and (Test-Path -LiteralPath (Join-Path $info.Home 'bin\java.exe'))) {
                return $info.Home
            }
        }
    }

    # 4. 常见安装目录
    $roots = New-Object 'System.Collections.Generic.List[string]'
    $bases = @($env:ProgramFiles, ${env:ProgramFiles(x86)}, $env:LOCALAPPDATA)
    foreach ($baseDir in $bases) {
        if (-not $baseDir) { continue }
        foreach ($vendor in @('Java', 'Eclipse Adoptium', 'AdoptOpenJDK', 'Microsoft', 'Zulu', 'BellSoft', 'Amazon Corretto', 'Semeru')) {
            $roots.Add((Join-Path $baseDir $vendor))
        }
    }
    if ($env:LOCALAPPDATA) {
        $roots.Add((Join-Path $env:LOCALAPPDATA 'Programs\Eclipse Adoptium'))
        $roots.Add((Join-Path $env:LOCALAPPDATA 'Programs\Microsoft'))
    }
    if ($env:USERPROFILE) {
        $roots.Add((Join-Path $env:USERPROFILE '.jdks'))
        $roots.Add((Join-Path $env:USERPROFILE '.gradle\jdks'))
    }
    $roots.Add((Join-Path $WorkRoot 'jdks'))
    $roots.Add((Join-Path $WorkRoot 'jdk-21'))

    foreach ($root in $roots) {
        if (-not (Test-Path -LiteralPath $root -PathType Container)) { continue }
        foreach ($dir in @(Get-ChildItem -LiteralPath $root -Directory -ErrorAction SilentlyContinue)) {
            if ($dir.Name -match '21') { $candidates.Add($dir.FullName) }
        }
    }

    $seen = New-Object 'System.Collections.Generic.HashSet[string]' ([StringComparer]::OrdinalIgnoreCase)
    foreach ($raw in $candidates) {
        $cand = ConvertTo-JdkHome $raw
        if (-not $cand) { continue }
        if (-not $seen.Add($cand)) { continue }
        if ((Get-JdkMajorFromHome $cand) -eq 21) { return $cand }
    }

    # 5. 再扫一遍自动下载缓存（处理解压后多一层目录的情况）
    $cacheRoot = Join-Path $WorkRoot 'jdk-21'
    if (Test-Path -LiteralPath $cacheRoot -PathType Container) {
        foreach ($exe in @(Get-ChildItem -LiteralPath $cacheRoot -Filter 'java.exe' -Recurse -Depth 3 -ErrorAction SilentlyContinue)) {
            if ($exe.FullName -match '\\bin\\java\.exe$') {
                $homeDir = Split-Path -Parent (Split-Path -Parent $exe.FullName)
                if (-not $seen.Add($homeDir)) { continue }
                if ((Get-JdkMajorFromHome $homeDir) -eq 21) { return $homeDir }
            }
        }
    }
    return $null
}

function Find-CachedJdk21([string]$CacheDir) {
    if (-not (Test-Path -LiteralPath $CacheDir -PathType Container)) { return $null }
    foreach ($dir in @(Get-ChildItem -LiteralPath $CacheDir -Directory -ErrorAction SilentlyContinue)) {
        if ((Get-JdkMajorFromHome $dir.FullName) -eq 21) { return $dir.FullName }
    }
    foreach ($exe in @(Get-ChildItem -LiteralPath $CacheDir -Filter 'java.exe' -Recurse -Depth 3 -ErrorAction SilentlyContinue)) {
        if ($exe.FullName -match '\\bin\\java\.exe$') {
            $homeDir = Split-Path -Parent (Split-Path -Parent $exe.FullName)
            if ((Get-JdkMajorFromHome $homeDir) -eq 21) { return $homeDir }
        }
    }
    return $null
}

function Install-Jdk21([string]$WorkRoot) {
    $cacheDir = Join-Path $WorkRoot 'jdk-21'
    $cached = Find-CachedJdk21 $cacheDir
    if ($cached) { return $cached }
    if (-not (Test-Path -LiteralPath $cacheDir)) {
        New-Item -ItemType Directory -Path $cacheDir -Force | Out-Null
    }

    $zip = Join-Path $cacheDir 'jdk-21-windows-x64.zip'
    $downloaded = $false
    if ((Test-Path -LiteralPath $zip) -and ((Get-Item -LiteralPath $zip).Length -gt 50MB)) {
        $downloaded = $true
    } else {
        $urls = New-Object 'System.Collections.Generic.List[string]'
        if ($env:GLORY_JDK_URL) { $urls.Add($env:GLORY_JDK_URL) }
        $urls.Add('https://mirrors.huaweicloud.com/openjdk/21.0.2/openjdk-21.0.2_windows-x64_bin.zip')
        $urls.Add('https://download.oracle.com/java/21/latest/jdk-21_windows-x64_bin.zip')

        foreach ($url in $urls) {
            Write-Host "[GloryForge] 正在下载 JDK 21（约 190 MB）: $url" -ForegroundColor Cyan
            $part = $zip + '.part'
            try {
                if (Test-Path -LiteralPath $part) { Remove-Item -LiteralPath $part -Force }
                [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
                $request = @{
                    Uri             = $url
                    OutFile         = $part
                    UseBasicParsing = $true
                    TimeoutSec      = 1800
                }
                $proxy = $env:HTTPS_PROXY
                if (-not $proxy) { $proxy = $env:HTTP_PROXY }
                if ($proxy) { $request['Proxy'] = $proxy }
                Invoke-WebRequest @request
                if (-not (Test-Path -LiteralPath $part) -or (Get-Item -LiteralPath $part).Length -lt 50MB) {
                    throw '下载的文件不完整'
                }
                Move-Item -LiteralPath $part -Destination $zip -Force
                $downloaded = $true
                break
            } catch {
                if (Test-Path -LiteralPath $part) { Remove-Item -LiteralPath $part -Force -ErrorAction SilentlyContinue }
                Write-Host "[GloryForge] 下载失败（$url）: $($_.Exception.Message)" -ForegroundColor Yellow
            }
        }
    }

    if (-not $downloaded) {
        throw 'JDK 21 自动下载失败。请手动安装 JDK 21（Temurin / Oracle / Microsoft 均可）后用 --java 指定，或设置 GLORY_JDK_URL 使用其他镜像。'
    }

    Write-Host '[GloryForge] 正在解压 JDK 21 ...' -ForegroundColor Cyan
    $tar = Get-Command 'tar.exe' -ErrorAction SilentlyContinue
    $extracted = $false
    if ($tar) {
        & $tar.Source -xf $zip -C $cacheDir
        if ($LASTEXITCODE -eq 0) { $extracted = $true }
    }
    if (-not $extracted) {
        Expand-Archive -LiteralPath $zip -DestinationPath $cacheDir -Force
    }

    $found = Find-CachedJdk21 $cacheDir
    if (-not $found) { throw "JDK 21 解压完成，但未在 $cacheDir 中找到可用的 JDK。" }
    # 解压成功后删除约 190 MB 的压缩包；解压失败时压缩包会保留以便重试。
    Remove-Item -LiteralPath $zip -Force -ErrorAction SilentlyContinue
    return $found
}

function Get-AsciiJdkHome([string]$HomeDir, [string]$WorkRoot) {
    if (Test-Ascii $HomeDir) { return $HomeDir }
    $link = Join-Path $WorkRoot ('jdk-' + (Get-StableHash $HomeDir))
    if (Ensure-Junction $link $HomeDir) { return $link }
    return $HomeDir
}

function Invoke-Launcher {
    if ($ShowHelp) {
        Show-Usage
        return 0
    }

    $gradlew = Join-Path $ProjectRoot 'gradlew.bat'
    if (-not (Test-Path -LiteralPath $gradlew -PathType Leaf)) {
        throw "找不到 gradlew.bat: $gradlew（请确认 run-client.bat 位于工程根目录）。"
    }

    $workRoot = Get-WorkRoot

    # ---- 工程路径含非 ASCII 字符时，通过 junction 换用纯 ASCII 路径 ----
    $runDir = $ProjectRoot
    if (-not (Test-Ascii $ProjectRoot)) {
        $link = Join-Path $workRoot ('project-' + (Get-StableHash $ProjectRoot))
        if (Ensure-Junction $link $ProjectRoot) {
            $runDir = $link
            Write-Host "[GloryForge] 工程路径含非 ASCII 字符，已改用联接路径: $link" -ForegroundColor DarkGray
        } else {
            Write-Host '[GloryForge] 警告: 工程路径含非 ASCII 字符，且无法创建 ASCII 联接，Gradle 可能启动失败。' -ForegroundColor Yellow
        }
    }
    $runGradlew = Join-Path $runDir 'gradlew.bat'

    # ---- Gradle 缓存路径含非 ASCII 字符时，同样换用 ASCII 联接 ----
    $gradleHome = Resolve-GradleUserHome $workRoot

    # ---- TEMP/TMP 含非 ASCII 字符时换到 ASCII 临时目录 ----
    foreach ($name in @('TEMP', 'TMP')) {
        $value = [Environment]::GetEnvironmentVariable($name)
        if ($value -and -not (Test-Ascii $value)) {
            $tmpDir = Join-Path $workRoot 'tmp'
            if (-not (Test-Path -LiteralPath $tmpDir)) {
                New-Item -ItemType Directory -Path $tmpDir -Force | Out-Null
            }
            [Environment]::SetEnvironmentVariable($name, $tmpDir, 'Process')
        }
    }

    # ---- 定位 JDK 21 ----
    $jdkHome = Find-Jdk21 $JavaArg $workRoot
    if ($jdkHome) {
        $jdkHome = Get-AsciiJdkHome $jdkHome $workRoot
    } else {
        if ($DryRun) {
            Write-Host '[GloryForge] 未找到 JDK 21（正式运行时会自动下载）。' -ForegroundColor Yellow
        } elseif ($NoDownload) {
            Write-Host '[GloryForge] 未找到 JDK 21。' -ForegroundColor Red
            Write-Host '  请安装 JDK 21 后用 --java "C:\path\to\jdk-21" 指定，'
            Write-Host '  或去掉 --no-download 让启动器自动下载（华为云镜像，约 190 MB）。'
            return 2
        } else {
            $jdkHome = Install-Jdk21 $workRoot
            $jdkHome = Get-AsciiJdkHome $jdkHome $workRoot
        }
    }

    # ---- 打印解析结果 ----
    $jdkDisplay = $jdkHome
    if (-not $jdkDisplay) { $jdkDisplay = '(未找到，正式运行时会自动下载)' }
    Write-Host "[GloryForge] 工程目录       : $ProjectRoot"
    Write-Host "[GloryForge] 运行目录       : $runDir"
    Write-Host "[GloryForge] JDK 21         : $jdkDisplay"
    Write-Host "[GloryForge] Gradle 缓存目录: $gradleHome"

    if ($DryRun) {
        $preview = '"' + $runGradlew + '" runClient --no-configuration-cache'
        foreach ($g in $GradleArgs) { $preview += ' ' + $g }
        Write-Host "[GloryForge] 将执行         : $preview"
        Write-Host '[GloryForge] --dry-run 模式：不启动游戏。' -ForegroundColor Green
        return 0
    }

    # ---- 应用环境并启动 ----
    $env:JAVA_HOME = $jdkHome
    $env:PATH = (Join-Path $jdkHome 'bin') + ';' + $env:PATH
    $env:GRADLE_USER_HOME = $gradleHome

    $argList = @('runClient', '--no-configuration-cache')
    foreach ($g in $GradleArgs) { $argList += $g }

    Write-Host ("[GloryForge] 启动客户端: gradlew.bat " + ($argList -join ' ')) -ForegroundColor Cyan
    $code = 1
    Push-Location -LiteralPath $runDir
    try {
        # Out-Host 让 Gradle 输出直接进入控制台；否则函数会把它当返回值捕获，
        # 导致游戏 / Gradle 日志被吞掉。
        & $runGradlew @argList | Out-Host
        $code = $LASTEXITCODE
    } finally {
        Pop-Location
    }

    if ($code -eq 0) {
        Write-Host '[GloryForge] 客户端已正常退出。' -ForegroundColor Green
    } else {
        Write-Host "[GloryForge] Gradle 执行失败，退出码: $code" -ForegroundColor Red
    }
    return $code
}

# ---------------------------------------------------------------------------
# 入口：捕获异常、按需暂停、返回退出码
# ---------------------------------------------------------------------------
$exitCode = 1
try {
    $exitCode = Invoke-Launcher
} catch {
    Write-Host "[GloryForge] 错误: $($_.Exception.Message)" -ForegroundColor Red
    $exitCode = 1
}

if (-not $ShowHelp -and -not $DryRun -and -not $NoPause -and $env:GLORY_NO_PAUSE -ne '1') {
    Write-Host ''
    try { Read-Host '按 Enter 键退出' | Out-Null } catch { }
}
exit $exitCode
