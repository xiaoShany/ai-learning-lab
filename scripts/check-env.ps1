# 检查运行环境：JDK / Maven / 模型环境变量
# 用法：powershell -ExecutionPolicy Bypass -File .\scripts\check-env.ps1

$ErrorActionPreference = "Continue"
$ok = $true

function Check-Command($name, $versionArgs) {
    $cmd = Get-Command $name -ErrorAction SilentlyContinue
    if ($null -eq $cmd) {
        Write-Host "[MISS] $name not found in PATH" -ForegroundColor Red
        return $false
    }
    Write-Host "[ OK ] $name -> $($cmd.Source)" -ForegroundColor Green
    try { & $name $versionArgs 2>&1 | Select-Object -First 2 | ForEach-Object { Write-Host "        $_" } } catch {}
    return $true
}

Write-Host "=== 1. Toolchain ===" -ForegroundColor Cyan
if (-not (Check-Command "java" "-version")) { $ok = $false }
if (-not (Check-Command "mvn" "-v")) { $ok = $false }

Write-Host ""
Write-Host "=== 2. JAVA_HOME ===" -ForegroundColor Cyan
if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
    Write-Host "[WARN] JAVA_HOME is empty. Maven may fail." -ForegroundColor Yellow
    Write-Host "       Example: `$env:JAVA_HOME='C:\Program Files\Java\jdk-21'"
} elseif (-not (Test-Path $env:JAVA_HOME)) {
    Write-Host "[FAIL] JAVA_HOME points to a missing path: $env:JAVA_HOME" -ForegroundColor Red
    $ok = $false
} else {
    Write-Host "[ OK ] JAVA_HOME=$env:JAVA_HOME" -ForegroundColor Green
}

Write-Host ""
Write-Host "=== 3. Model settings ===" -ForegroundColor Cyan
$vars = @("AI_BASE_URL", "AI_API_KEY", "AI_CHAT_MODEL", "AI_EMBEDDING_MODEL")
foreach ($v in $vars) {
    $value = [Environment]::GetEnvironmentVariable($v)
    if ([string]::IsNullOrWhiteSpace($value)) {
        Write-Host "[WARN] $v is not set (application.yml has defaults)" -ForegroundColor Yellow
    } else {
        $shown = if ($v -eq "AI_API_KEY") { "****" + $value.Substring([Math]::Max(0, $value.Length - 4)) } else { $value }
        Write-Host "[ OK ] $v=$shown" -ForegroundColor Green
    }
}

Write-Host ""
Write-Host "=== 4. Optional ===" -ForegroundColor Cyan
if (Get-Command "docker" -ErrorAction SilentlyContinue) { Write-Host "[ OK ] docker available (pgvector profile)" -ForegroundColor Green }
else { Write-Host "[ -- ] docker not found (in-memory vector store still works)" }

Write-Host ""
if ($ok) {
    Write-Host "Environment looks good. Run: mvn -pl ai-springai spring-boot:run" -ForegroundColor Green
} else {
    Write-Host "Fix the [MISS]/[FAIL] items above first." -ForegroundColor Red
    Write-Host "Install JDK 21 : winget install EclipseAdoptium.Temurin.21.JDK"
    Write-Host "Install Maven  : winget install Apache.Maven"
}
