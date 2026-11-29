# 将 PostgreSQL、Redis、RabbitMQ 的旧 bind mount 数据迁移到 Docker 命名卷。
# 适用于 Windows PowerShell + Docker Desktop；请在维护窗口执行。
$ErrorActionPreference = 'Stop'

$dockerDir = Split-Path -Parent $PSScriptRoot
$composeFile = Join-Path $dockerDir 'docker-compose.yml'
$migrations = @(
    @{ Service = 'postgres'; Source = (Join-Path $dockerDir 'data/postgres'); Volume = 'lqedu_postgres_data'; Image = 'postgres:16.6-alpine'; Owner = 'postgres:postgres' },
    @{ Service = 'redis'; Source = (Join-Path $dockerDir 'data/redis'); Volume = 'lqedu_redis_data'; Image = 'redis:7.4-alpine'; Owner = 'redis:redis' },
    @{ Service = 'rabbitmq'; Source = (Join-Path $dockerDir 'data/rabbitmq'); Volume = 'lqedu_rabbitmq_data'; Image = 'rabbitmq:3.13.7-management-alpine'; Owner = 'rabbitmq:rabbitmq' }
)

function Invoke-Compose {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Arguments)
    & docker compose -f $composeFile @Arguments
    if ($LASTEXITCODE -ne 0) { throw "docker compose failed: $Arguments" }
}

function Test-HasData([string]$Path) {
    return (Test-Path $Path) -and $null -ne (Get-ChildItem -Force $Path | Select-Object -First 1)
}

foreach ($migration in $migrations) {
    if (Test-HasData $migration.Source) {
        $volumeExists = (& docker volume inspect $migration.Volume 2>$null; $LASTEXITCODE -eq 0)
        if ($volumeExists) {
            & docker run --rm -v "$($migration.Volume):/target" alpine:3.20 sh -ec '[ -z "$(find /target -mindepth 1 -maxdepth 1 -print -quit)" ]'
            if ($LASTEXITCODE -ne 0) { throw "命名卷 $($migration.Volume) 已包含数据，已取消以防覆盖。" }
        }
    }
}

Write-Host '停止中间件并迁移持久化数据到 Docker 命名卷...'
Invoke-Compose stop postgres redis rabbitmq
Invoke-Compose rm -sf postgres redis rabbitmq
foreach ($migration in $migrations) {
    & docker volume inspect $migration.Volume 2>$null
    if ($LASTEXITCODE -eq 0) {
        & docker volume rm $migration.Volume | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "删除空卷 $($migration.Volume) 失败。" }
    }
}

Invoke-Compose create postgres redis rabbitmq
foreach ($migration in $migrations) {
    if (Test-HasData $migration.Source) {
        & docker run --rm -v "$($migration.Source):/source:ro" -v "$($migration.Volume):/target" alpine:3.20 sh -ec 'cp -a /source/. /target/'
        if ($LASTEXITCODE -ne 0) { throw "复制 $($migration.Service) 数据失败。" }
        & docker run --rm -v "$($migration.Volume):/target" --entrypoint sh $migration.Image -ec "chown -R $($migration.Owner) /target"
        if ($LASTEXITCODE -ne 0) { throw "修复 $($migration.Service) 数据目录所有权失败。" }
    }
}
Invoke-Compose start postgres redis rabbitmq
Write-Host "迁移完成。请执行：docker compose -f $composeFile ps"
