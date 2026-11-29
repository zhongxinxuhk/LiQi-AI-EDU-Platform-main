# 将旧版 .\data\postgres bind mount 无损迁移至 Docker 命名卷。
# 适用于 Windows PowerShell + Docker Desktop。
$ErrorActionPreference = 'Stop'

$dockerDir = Split-Path -Parent $PSScriptRoot
$composeFile = Join-Path $dockerDir 'docker-compose.yml'
$legacyDataDir = Join-Path $dockerDir 'data/postgres'
$volumeName = 'lqedu_postgres_data'

function Invoke-Compose {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Arguments)
    & docker compose -f $composeFile @Arguments
    if ($LASTEXITCODE -ne 0) { throw "docker compose failed: $Arguments" }
}

if (-not (Test-Path $legacyDataDir) -or -not (Get-ChildItem -Force $legacyDataDir | Select-Object -First 1)) {
    Write-Host "未检测到旧数据目录：$legacyDataDir"
    Write-Host "无需迁移。直接执行：docker compose -f $composeFile up -d postgres"
    exit 0
}

$volumeExists = (& docker volume inspect $volumeName 2>$null; $LASTEXITCODE -eq 0)
if ($volumeExists) {
    & docker run --rm -v "${volumeName}:/target" alpine:3.20 sh -ec '[ -z "$(find /target -mindepth 1 -maxdepth 1 -print -quit)" ]'
    if ($LASTEXITCODE -ne 0) {
        throw "命名卷 $volumeName 已包含数据，已取消以防覆盖。"
    }
}

Write-Host '停止 PostgreSQL，开始迁移数据到 Docker 命名卷...'
Invoke-Compose stop postgres
Invoke-Compose rm -sf postgres
if ($volumeExists) {
    # 空卷可能来自一次失败的迁移；删除后让 Compose 以正确标签重新创建。
    & docker volume rm $volumeName | Out-Null
    if ($LASTEXITCODE -ne 0) { throw '删除空 Docker 命名卷失败。' }
}

Invoke-Compose create postgres
& docker run --rm -v "${legacyDataDir}:/source:ro" -v "${volumeName}:/target" alpine:3.20 sh -ec 'cp -a /source/. /target/'
if ($LASTEXITCODE -ne 0) { throw '复制 PostgreSQL 数据目录失败。' }
& docker run --rm -v "${volumeName}:/target" --entrypoint sh postgres:16.6-alpine -ec 'chown -R postgres:postgres /target'
if ($LASTEXITCODE -ne 0) { throw '修复 PostgreSQL 数据目录所有权失败。' }
Invoke-Compose start postgres
Write-Host "迁移完成。请执行：docker compose -f $composeFile ps postgres"
