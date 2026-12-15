# 一键启动脚本
# 用法：
#   powershell -ExecutionPolicy Bypass -File .\scripts\start.ps1 springai
#   powershell -ExecutionPolicy Bypass -File .\scripts\start.ps1 lc4j
#   powershell -ExecutionPolicy Bypass -File .\scripts\start.ps1 graph
#   powershell -ExecutionPolicy Bypass -File .\scripts\start.ps1 springai -Pg

param(
    [Parameter(Position = 0)]
    [ValidateSet("springai", "lc4j", "graph")]
    [string]$Module = "springai",
    [switch]$Pg
)

$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# 1. 读取根目录 .env（如果存在）
$envFile = Join-Path $root ".env"
if (Test-Path $envFile) {
    Write-Host "Loading $envFile" -ForegroundColor Cyan
    Get-Content $envFile | ForEach-Object {
        $line = $_.Trim()
        if ($line -eq "" -or $line.StartsWith("#")) { return }
        $idx = $line.IndexOf("=")
        if ($idx -le 0) { return }
        $key = $line.Substring(0, $idx).Trim()
        $val = $line.Substring($idx + 1).Trim()
        [Environment]::SetEnvironmentVariable($key, $val, "Process")
    }
}

# 2. 校验 JAVA_HOME
if (-not [string]::IsNullOrWhiteSpace($env:JAVA_HOME) -and -not (Test-Path $env:JAVA_HOME)) {
    Write-Host "JAVA_HOME is invalid: $env:JAVA_HOME" -ForegroundColor Red
    exit 1
}

$artifact = switch ($Module) {
    "springai" { "ai-springai" }
    "lc4j" { "ai-langchain4j" }
    "graph" { "ai-langgraph4j" }
}

Write-Host "Starting $artifact ..." -ForegroundColor Green

if ($Pg -and $Module -eq "springai") {
    mvn -pl $artifact spring-boot:run "-Dspring-boot.run.profiles=pgvector"
} else {
    mvn -pl $artifact spring-boot:run
}
