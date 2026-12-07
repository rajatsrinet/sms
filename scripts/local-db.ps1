# Start/stop the local dev PostgreSQL cluster (root/root, port 5433).  Usage: .\scripts\local-db.ps1 start|stop|status
param([ValidateSet('start','stop','status')][string]$Action = 'start')
$bin  = 'C:\Program Files\PostgreSQL\18\bin\pg_ctl.exe'
$data = 'D:\school-management-project\pgdata'
if ($Action -eq 'start') { Start-Process $bin -ArgumentList "-D `"$data`" -o `"-p 5433`" -l `"$data\server.log`" start" -NoNewWindow }
else { & $bin -D $data $Action }
