param([string[]]$Suite=@('test:learning-reader','test:catalog','test:e2e','test:review','test:deep-reader','test:spring-core-reader','test:spring-advanced-reader','test:database-basics-reader','test:data-admin'),[int]$BackendPort=18081,[int]$WebPort=15181)
$AllSuites=@('test:e2e','test:review','test:interactions','test:ai','test:regressions','test:details','test:knowledge','test:knowledge-layout','test:polish','test:explanations','test:explanation-reader','test:deep-reader','test:learning-reader','test:catalog','test:spring-core-reader','test:spring-advanced-reader','test:database-basics-reader','test:explanation-pack','test:data-admin')
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
foreach($case in $Suite){if($case -notin $AllSuites){throw "Unknown E2E suite: $case"}}
foreach($port in @($BackendPort,$WebPort)){if(Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue){throw "Test port $port is already in use"}}
$runId=[guid]::NewGuid().ToString('N')
$runPath=Join-Path $root "backend/target/e2e-$runId"
New-Item -ItemType Directory -Path $runPath | Out-Null
$backendProcess=$null;$webProcess=$null
$environmentNames=@('ADMIN_USERNAME','ADMIN_PASSWORD','SEED_PATH','DB_URL','DB_USER','DB_PASSWORD','UPLOAD_DIR','SERVER_ADDRESS','SERVER_PORT','COOKIE_SECURE','AI_ENABLED','API_PROXY_TARGET','TEST_BASE_URL','TEST_ADMIN_PASSWORD','TEST_ENVIRONMENT_ID')
$saved=@{};foreach($name in $environmentNames){$saved[$name]=[Environment]::GetEnvironmentVariable($name,'Process')}
try {
 $env:TEST_ENVIRONMENT_ID=$runId;$env:TEST_ADMIN_PASSWORD='e2e-'+[guid]::NewGuid().ToString('N');$env:ADMIN_PASSWORD=$env:TEST_ADMIN_PASSWORD
 $env:ADMIN_USERNAME='admin';$env:SEED_PATH=Join-Path $root 'content/Java.md'
 $env:DB_URL="jdbc:h2:file:$($runPath.Replace('\','/'))/database;MODE=MySQL;DATABASE_TO_LOWER=TRUE";$env:DB_USER='sa';$env:DB_PASSWORD=''
 $env:UPLOAD_DIR=Join-Path $runPath 'uploads';$env:SERVER_ADDRESS='127.0.0.1';$env:SERVER_PORT="$BackendPort";$env:COOKIE_SECURE='false';$env:AI_ENABLED='false'
 $env:API_PROXY_TARGET="http://127.0.0.1:$BackendPort";$env:TEST_BASE_URL="http://127.0.0.1:$WebPort"
 $jar=Join-Path $root 'backend/target/interview-site-1.0.0.jar'
 if(!(Test-Path -LiteralPath $jar)){throw 'Run scripts/verify.ps1 first to build the application'}
 $backendProcess=Start-Process java -ArgumentList @('-jar',$jar,'--app.test-environment-enabled=true',"--app.test-environment-id=$runId") -WorkingDirectory "$root/backend" -WindowStyle Hidden -PassThru -RedirectStandardOutput "$runPath/backend.log" -RedirectStandardError "$runPath/backend-error.log"
 $webProcess=Start-Process node -ArgumentList @('node_modules/vite/bin/vite.js','--host','127.0.0.1','--port',"$WebPort",'--strictPort') -WorkingDirectory "$root/frontend" -WindowStyle Hidden -PassThru -RedirectStandardOutput "$runPath/web.log" -RedirectStandardError "$runPath/web-error.log"
 $healthy=$false
 for($attempt=0;$attempt -lt 120;$attempt++){
  if($backendProcess.HasExited -or $webProcess.HasExited){throw "A test service exited; inspect $runPath"}
  try{
   $response=Invoke-RestMethod "$env:TEST_BASE_URL/api/test-environment"
   # Tomcat accepts requests before ApplicationRunner finishes importing the bank.
   $seeded=Test-Path -LiteralPath "$runPath/backend.log"
   if($seeded){$seeded=Select-String -LiteralPath "$runPath/backend.log" -SimpleMatch 'Explanation publication:' -Quiet}
   if($response.id -eq $runId -and $seeded){$healthy=$true;break}
  }catch{}
  Start-Sleep -Milliseconds 500
 }
 if(!$healthy){throw "Test services did not become ready; inspect $runPath"}
 Push-Location "$root/frontend"
 # 各套件的标准输出和错误输出先落到文件，结束后回显；失败时把错误输出末尾写成注解——CI 日志需要管理员权限才能查看，注解未登录也能读到。
 $savedEncoding=[Console]::OutputEncoding
 try {
  # npm 输出按控制台编码解码：切成 UTF-8，中文报错才不会变成乱码；没有控制台时保持原样。
  try {[Console]::OutputEncoding=[Text.Encoding]::UTF8}catch{}
  foreach($case in $Suite){
   $outLog="$runPath/suite-out.log";$errLog="$runPath/suite-err.log"
   $suiteProcess=Start-Process npm.cmd -ArgumentList @('run',$case) -WorkingDirectory "$root/frontend" -NoNewWindow -PassThru -RedirectStandardOutput $outLog -RedirectStandardError $errLog
   $suiteProcess.WaitForExit()
   foreach($stream in @($outLog,$errLog)){Get-Content -LiteralPath $stream | ForEach-Object { Write-Output $_ }}
   if($suiteProcess.ExitCode -ne 0){
    # 报错通常在错误输出的最后几行；没有错误输出时退回标准输出的末尾。
    $detail=@(Get-Content -LiteralPath $errLog | Where-Object { $_.Trim() } | Select-Object -Last 80) -join "`n"
    if(!$detail){$detail=@(Get-Content -LiteralPath $outLog | Where-Object { $_.Trim() } | Select-Object -Last 40) -join "`n"}
    $detail=($detail -replace "$([char]27)\[[0-9;]*[A-Za-z]",'').Replace('%','%25').Replace("`n",'%0A');if($detail.Length -gt 3500){$detail=$detail.Substring(0,3500)}
    Write-Output "::error::E2E suite failed: $case（详见上方 npm run $case 输出）"
    if($detail){Write-Output "::error::$detail"}
    throw "E2E suite failed: $case"
   }
  }
 } finally {
  try {[Console]::OutputEncoding=$savedEncoding}catch{};Pop-Location
 }
} finally {
 foreach($process in @($webProcess,$backendProcess)){if($process -and !$process.HasExited){Stop-Process -Id $process.Id -ErrorAction SilentlyContinue}}
 foreach($name in $environmentNames){[Environment]::SetEnvironmentVariable($name,$saved[$name],'Process')}
 Write-Output "Isolated test artifacts: $runPath"
}
