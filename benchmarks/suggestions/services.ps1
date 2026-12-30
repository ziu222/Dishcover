# Starts or stops the four services behind GET /matching/suggestions, plus benchmark data.
#   .\benchmarks\suggestions\services.ps1 start
#   .\benchmarks\suggestions\services.ps1 stop
# Needs: Docker running, docker-setup\.env, and jars built with
#   .\mvnw.cmd -DskipTests package -pl user,inventory,recipe,matching -am
param([Parameter(Mandatory)][ValidateSet('start', 'stop')][string]$Action)

$root = (Resolve-Path "$PSScriptRoot\..\..").Path
$work = "$root\target\benchmark"
$pidFile = "$work\pids.txt"
New-Item -ItemType Directory -Force $work | Out-Null

function Stop-Services {
    if (-not (Test-Path $pidFile)) { return }
    foreach ($id in Get-Content $pidFile) {
        $process = Get-Process -Id $id -ErrorAction SilentlyContinue
        # Windows reuses process ids, so only stop java
        # /T: Oracle's java.exe on PATH only launches the real JVM as a child process
        if ($process -and $process.ProcessName -eq 'java') { taskkill /T /F /PID $id | Out-Null }
    }
    Remove-Item $pidFile
    Start-Sleep 2
}

Stop-Services
if ($Action -eq 'stop') { 'Stopped.'; return }

foreach ($line in Get-Content "$root\docker-setup\.env") {
    if ($line -match '^\s*([A-Z_]+)=(.*)$') { Set-Item "env:$($Matches[1])" $Matches[2] }
}
if ($env:MONGO_HOST_PORT) { $env:MONGO_PORT = $env:MONGO_HOST_PORT }

foreach ($service in 'user', 'inventory', 'recipe', 'matching') {
    $jar = Get-ChildItem "$root\$service\target\$service-*.jar" | Select-Object -First 1
    # run a copy, so Maven can rebuild the original while the service is up
    Copy-Item $jar.FullName "$work\$service.jar" -Force
    $javaArgs = @('-Xmx256m', '-XX:+UseSerialGC', '-jar', "`"$work\$service.jar`"")
    if ($service -eq 'recipe') { $javaArgs += '--spring.profiles.active=seed' }
    $process = Start-Process java -ArgumentList $javaArgs -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput "$work\$service.log" -RedirectStandardError "$work\$service.err.log"
    Add-Content $pidFile $process.Id
}

$ports = @{ user = 8081; inventory = 8082; recipe = 8083; matching = 8084 }
foreach ($service in $ports.Keys) {
    $deadline = (Get-Date).AddSeconds(120)
    while (-not (Get-NetTCPConnection -State Listen -LocalPort $ports[$service] -ErrorAction SilentlyContinue)) {
        if ((Get-Date) -gt $deadline) { throw "$service did not start, see $work\$service.log" }
        Start-Sleep 1
    }
}

# copy the file in: piping it through Windows PowerShell would damage the Vietnamese text
docker cp -q "$PSScriptRoot\seed.sql" larder-postgres:/tmp/benchmark-seed.sql
docker exec larder-postgres psql -q -v ON_ERROR_STOP=1 -U $env:POSTGRES_USER -d $env:POSTGRES_DB -f /tmp/benchmark-seed.sql
if ($LASTEXITCODE) { throw 'Loading seed.sql failed' }
'Ready.'
