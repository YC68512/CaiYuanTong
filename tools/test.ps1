#Requires -Version 7.0
<#
.SYNOPSIS
    一键运行纯 JVM 单元测试（等价于 gradlew :app:testDebugUnitTest，带中文路径兼容处理）。

.DESCRIPTION
    Windows 上 Gradle 把测试 worker 的类路径写进 @argfile（用 Gradle 守护进程的默认字符集），
    而 java 启动器按系统 ANSI 代码页（中文 Windows 为 GBK）读取它。gradle.properties 里设了
    -Dfile.encoding=UTF-8，项目路径一旦含中文，测试类路径会被解成乱码，表现为
    java.lang.ClassNotFoundException: com.caityuantong.app.UnitTests。

    本脚本只在「Windows + 仓库路径含非 ASCII 字符」时，把守护进程字符集改回 GBK 再跑测试；
    其他情况与直接执行 gradlew 等价。

    优先使用本地已解压的 Gradle 发行版（GRADLE_HOME → wrapper 缓存 → gradlew），
    这样离线环境不会因为 wrapper 尝试下载而失败。

.EXAMPLE
    pwsh tools/test.ps1
#>
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$isWindowsHost = $IsWindows

# 1) 找 Gradle 可执行文件
function Find-Gradle {
    $bin = if ($isWindowsHost) { 'gradle.bat' } else { 'gradle' }

    if ($env:GRADLE_HOME) {
        $cand = Join-Path $env:GRADLE_HOME "bin/$bin"
        if (Test-Path $cand) { return $cand }
    }

    $wrapperProps = Join-Path $root 'gradle/wrapper/gradle-wrapper.properties'
    if (Test-Path $wrapperProps) {
        $urlLine = Select-String -Path $wrapperProps -Pattern '^distributionUrl=(.*)$' | Select-Object -First 1
        if ($urlLine) {
            # 例：gradle-8.13-bin.zip → 发行版目录 gradle-8.13-bin / 解压目录 gradle-8.13
            $zipName = [System.IO.Path]::GetFileName($urlLine.Matches[0].Groups[1].Value.Trim())
            $distName = $zipName -replace '\.zip$', ''
            $version = $distName -replace '-(bin|all)$', ''
            $dists = Join-Path $env:USERPROFILE '.gradle/wrapper/dists'
            if (Test-Path $dists) {
                $found = Get-ChildItem $dists -Directory -Filter $distName -ErrorAction SilentlyContinue |
                    ForEach-Object { Get-ChildItem $_.FullName -Directory -ErrorAction SilentlyContinue } |
                    ForEach-Object { Join-Path $_.FullName (Join-Path $version "bin/$bin") } |
                    Where-Object { Test-Path $_ } |
                    Select-Object -First 1
                if ($found) { return $found }
            }
        }
    }

    return Join-Path $root $(if ($isWindowsHost) { 'gradlew.bat' } else { 'gradlew' })
}

$gradle = Find-Gradle
if (-not (Test-Path $gradle)) { throw "找不到 Gradle：$gradle（可设置 GRADLE_HOME）" }
if (-not $env:JAVA_HOME -and -not (Get-Command java -ErrorAction SilentlyContinue)) {
    throw '找不到 JDK：请先设置 JAVA_HOME（JDK 17 及以上）'
}

$gradleArgs = @('--no-daemon')

# 只在 Windows 且仓库路径含非 ASCII 字符时需要：让守护进程用系统 ANSI 字符集写 @argfile
if ($isWindowsHost -and ($root -match '[^\x00-\x7F]')) {
    $jvmArgs = '-Xmx3072m'
    $props = Join-Path $root 'gradle.properties'
    if (Test-Path $props) {
        $line = Select-String -Path $props -Pattern '^org\.gradle\.jvmargs=(.*)$' | Select-Object -First 1
        if ($line) { $jvmArgs = $line.Matches[0].Groups[1].Value }
    }
    $gradleArgs += "-Dorg.gradle.jvmargs=$jvmArgs -Dfile.encoding=GBK"
}

$gradleArgs += ':app:testDebugUnitTest'

& $gradle @gradleArgs
$code = $LASTEXITCODE
if ($code -ne 0) { exit $code }

$report = Join-Path $root 'app/build/test-results/testDebugUnitTest/TEST-com.caityuantong.app.UnitTests.xml'
if (Test-Path $report) {
    $suite = ([xml](Get-Content $report -Raw)).testsuite
    "单元测试：{0} 项，失败 {1}，错误 {2}，跳过 {3}" -f $suite.tests, $suite.failures, $suite.errors, $suite.skipped
}
