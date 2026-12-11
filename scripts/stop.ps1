# 知析 · 校园文本智能分析系统 —— 一键停止
# 由「停止系统.bat」调用；按端口定位进程，停止主服务与推理服务。
$ErrorActionPreference = 'Continue'

Write-Host ''
Write-Host '============================================'
Write-Host '   知析 · 校园文本智能分析系统  正在停止'
Write-Host '============================================'
Write-Host ''

foreach ($port in 8080, 8001) {
    $conns = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
    if ($conns) {
        $conns | Select-Object -ExpandProperty OwningProcess -Unique | ForEach-Object {
            Stop-Process -Id $_ -Force -ErrorAction SilentlyContinue
            Write-Host "      已停止端口 $port（进程 $($_)）"
        }
    }
    else {
        Write-Host "      端口 $port 未在运行"
    }
}

Write-Host ''
Write-Host '本地大模型服务（端口 11434）默认保留，避免下次启动重新加载模型。'
Write-Host '如需释放显存，可手动结束 llama-server 进程。'
