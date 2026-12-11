# 知析 · 校园文本智能分析系统 —— 一键启动
# 由「启动系统.bat」调用；所有路径基于本脚本所在目录自动推导，不依赖外部编码设置。
$ErrorActionPreference = 'Continue'

$proj    = Split-Path -Parent $PSScriptRoot
$jar     = Join-Path $proj 'target\校园文本智能分析系统.jar'
$logs    = Join-Path $proj 'logs'
$llmExe  = 'D:\本地大模型\llama.cpp\llama-server.exe'
$llmModel = 'D:\本地大模型\models\Qwen2.5-7B-Instruct-Q4_K_M.gguf'
$llmWork = 'D:\本地大模型\llama.cpp'
$pyProj  = 'C:\Users\方越\PycharmProjects3\本地推理服务'
$pyExe   = 'C:\Users\方越\AppData\Local\Programs\Python\Python313\python.exe'
$javaExe = 'D:\java\bin\java.exe'
$mvnExe  = 'D:\apache-maven-3.8.7-bin\apache-maven-3.8.7\bin\mvn.cmd'

Write-Host ''
Write-Host '============================================'
Write-Host '   知析 · 校园文本智能分析系统  正在启动'
Write-Host '============================================'
Write-Host ''

if (-not (Test-Path -LiteralPath $jar)) {
    Write-Host '[提示] 未找到程序包，正在打包，请稍候...'
    $env:JAVA_HOME = 'D:\java'
    & $mvnExe -f (Join-Path $proj 'pom.xml') -B -DskipTests package
}
if (-not (Test-Path -LiteralPath $jar)) {
    Write-Host '[错误] 打包失败，未生成程序包'
    exit 1
}

function Test-Port([int]$port) {
    return [bool](Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue)
}

Write-Host '[1/3] 本地大模型服务（端口 11434）'
if (-not (Test-Port 11434)) {
    if (Test-Path -LiteralPath $llmExe) {
        Start-Process -FilePath $llmExe `
            -ArgumentList '-m', $llmModel, '--host', '127.0.0.1', '--port', '11434', '-ngl', '99', '-c', '4096', '--threads', '10', '--parallel', '1', '--alias', 'qwen2.5-7b-instruct' `
            -WorkingDirectory $llmWork -WindowStyle Hidden `
            -RedirectStandardOutput (Join-Path $llmWork 'server.log') `
            -RedirectStandardError (Join-Path $llmWork 'server.err')
        Write-Host '      已启动本地大模型'
    }
    else {
        Write-Host '      [警告] 未找到 llama-server.exe，跳过'
    }
}
else {
    Write-Host '      已在运行'
}

Write-Host '[2/3] 本地推理服务（端口 8001）'
if (-not (Test-Port 8001)) {
    if ((Test-Path -LiteralPath $pyExe) -and (Test-Path -LiteralPath $pyProj)) {
        Start-Process -FilePath $pyExe `
            -ArgumentList '-m', 'uvicorn', 'app:app', '--host', '127.0.0.1', '--port', '8001' `
            -WorkingDirectory $pyProj -WindowStyle Hidden
        Write-Host '      已启动推理服务'
    }
    else {
        Write-Host '      [提示] 未找到推理服务目录或 Python，跳过'
    }
}
else {
    Write-Host '      已在运行'
}

Write-Host '[3/3] 主服务（端口 8080）'
if (-not (Test-Port 8080)) {
    if (-not (Test-Path -LiteralPath $logs)) { New-Item -ItemType Directory -Path $logs | Out-Null }
    Start-Process -FilePath $javaExe `
        -ArgumentList '-jar', $jar `
        -WorkingDirectory $proj -WindowStyle Hidden `
        -RedirectStandardOutput (Join-Path $logs 'app.out.log') `
        -RedirectStandardError (Join-Path $logs 'app.err.log')
    Write-Host '      已启动主服务'
}
else {
    Write-Host '      已在运行'
}

Write-Host ''
Write-Host '等待服务就绪（约 25 秒）...'
Start-Sleep -Seconds 25
try {
    $r = Invoke-RestMethod -Uri 'http://127.0.0.1:8080/api/retrieval/health' -TimeoutSec 10
    Write-Host ('      数据库: ' + $r.data.db + '   文档数: ' + $r.data.dbDocuments + '   索引数: ' + $r.data.luceneDocs)
}
catch {
    Write-Host '      [警告] 服务未就绪，请查看 logs\app.err.log'
}

Write-Host ''
Write-Host '启动完成，浏览器已打开 http://localhost:8080'
Start-Process 'http://localhost:8080'
