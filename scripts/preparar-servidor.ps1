# Monta ou atualiza a pasta servidor-local com os mods do manifesto e o mod compilado.
# Configurações que já existem só são trocadas com -AtualizarConfiguracoes.
param([switch]$AtualizarConfiguracoes)

. "$PSScriptRoot\comum.ps1"
Assert-ServidorDesligado
$jar = Get-JarDoMod

$mods = Join-Path $Servidor 'mods'
New-Item -ItemType Directory -Force $mods | Out-Null

$inicializador = Join-Path $Servidor 'fabric-server.jar'
if (-not (Test-Path $inicializador)) {
    Invoke-WebRequest "https://meta.fabricmc.net/v2/versions/loader/$($Manifesto.minecraft)/$($Manifesto.fabricLoader)/$($Manifesto.fabricInstalador)/server/jar" -OutFile $inicializador -UseBasicParsing
}

$modsDoServidor = $Manifesto.mods | Where-Object lado -ne 'cliente'
foreach ($mod in $modsDoServidor) {
    Save-Arquivo $mod.url (Join-Path $mods $mod.arquivo) $mod.sha512
}

$manuaisDoServidor = $Manifesto.manuais | Where-Object lado -ne 'cliente'
foreach ($mod in $manuaisDoServidor) {
    $arquivo = Join-Path $mods $mod.arquivo
    if (-not (Test-Path -LiteralPath $arquivo)) {
        Write-Warning "Falta baixar à mão $($mod.arquivo) em $($mod.pagina) e colocar em servidor-local\mods."
    } elseif ((Get-FileHash -LiteralPath $arquivo -Algorithm SHA512).Hash -ne $mod.sha512) {
        Write-Warning "O arquivo $($mod.arquivo) é diferente do testado. Baixe de novo em $($mod.pagina)."
    }
}

Get-ChildItem $mods -Filter 'servidor-survival-*.jar' | Remove-Item
Copy-Item $jar.FullName $mods

$origem = Join-Path $Raiz 'config-servidor'
foreach ($arquivo in Get-ChildItem $origem -Recurse -File | Where-Object Name -ne 'mods.json') {
    $destino = Join-Path $Servidor $arquivo.FullName.Substring($origem.Length + 1)
    if ($AtualizarConfiguracoes -or -not (Test-Path $destino)) {
        New-Item -ItemType Directory -Force (Split-Path $destino) | Out-Null
        Copy-Item $arquivo.FullName $destino
    }
}

# Nomes dos itens em português, para o site. O arquivo é da Mojang, então não vai para o repositório.
$idioma = Join-Path $Servidor 'config\servidorsurvival'
New-Item -ItemType Directory -Force $idioma | Out-Null
Save-Arquivo $Manifesto.idioma.url (Join-Path $idioma $Manifesto.idioma.arquivo) $Manifesto.idioma.sha512

$extras = Get-ChildItem $mods -Filter '*.jar' | Where-Object { $_.Name -notin $modsDoServidor.arquivo -and $_.Name -notin $manuaisDoServidor.arquivo -and $_.Name -ne $jar.Name }
if ($extras) { Write-Warning "Mods fora do manifesto: $($extras.Name -join ', ')" }

$eula = Join-Path $Servidor 'eula.txt'
if (-not (Test-Path $eula) -or -not (Select-String -Path $eula -Pattern '^eula=true' -Quiet)) {
    Write-Warning 'Leia https://aka.ms/MinecraftEULA e, se concordar, escreva eula=true em servidor-local\eula.txt.'
}

Write-Output "Servidor pronto com $($modsDoServidor.Count + 1) mods. Para ligar: .\iniciar-servidor.ps1"
