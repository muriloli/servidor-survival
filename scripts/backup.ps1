# Copia o mundo (com o banco do mod), os logins e as configurações para backups/, com o servidor desligado.
# Para restaurar: desligar o servidor, apagar world, EasyAuth e config de servidor-local e extrair o .zip nela.
param([int]$Manter = 14)

. "$PSScriptRoot\comum.ps1"
Assert-ServidorDesligado

$pasta = Join-Path $Raiz 'backups'
New-Item -ItemType Directory -Force $pasta | Out-Null
$destino = Join-Path $pasta ("servidor-{0:yyyy-MM-dd-HHmmss}.zip" -f (Get-Date))
$parcial = "$destino.parcial"

$zip = [IO.Compression.ZipFile]::Open($parcial, 'Create')
try {
    foreach ($nome in 'world', 'EasyAuth', 'config', 'server.properties', 'ops.json', 'whitelist.json', 'banned-players.json', 'banned-ips.json') {
        $caminho = Join-Path $Servidor $nome
        if (-not (Test-Path $caminho)) { continue }
        foreach ($arquivo in Get-ChildItem $caminho -Recurse -File -Force | Where-Object Name -ne 'session.lock') {
            $entrada = $arquivo.FullName.Substring($Servidor.Length + 1).Replace('\', '/')
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $arquivo.FullName, $entrada) | Out-Null
        }
    }
} finally {
    $zip.Dispose()
}

Move-Item $parcial $destino
Get-ChildItem $pasta -Filter 'servidor-*.zip' | Sort-Object Name -Descending | Select-Object -Skip $Manter | Remove-Item
Write-Output ("Backup criado: {0} ({1:N1} MB)" -f $destino, ((Get-Item $destino).Length / 1MB))
