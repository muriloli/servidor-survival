# Gera build/modpack/servidor-survival-<versao>.mrpack: links oficiais dos mods prontos, o jar do nosso mod, os de mods-adaptados e as configurações de config-modpack e config-cliente.
. "$PSScriptRoot\comum.ps1"
$jar = Get-JarDoMod
$versao = $jar.BaseName -replace '^servidor-survival-', ''

$arquivos = foreach ($mod in $Manifesto.mods | Where-Object lado -ne 'servidor') {
    [ordered]@{
        path = "$(if ($mod.pasta) { $mod.pasta } else { 'mods' })/$($mod.arquivo)"
        hashes = [ordered]@{ sha1 = $mod.sha1; sha512 = $mod.sha512 }
        env = [ordered]@{ client = $(if ($mod.opcional) { 'optional' } else { 'required' }); server = $(if ($mod.lado -eq 'cliente') { 'unsupported' } else { 'required' }) }
        downloads = @($mod.url)
        fileSize = $mod.tamanho
    }
}

$indice = [ordered]@{
    formatVersion = 1
    game = 'minecraft'
    versionId = $versao
    name = 'Servidor Survival'
    files = @($arquivos)
    dependencies = [ordered]@{ minecraft = $Manifesto.minecraft; 'fabric-loader' = $Manifesto.fabricLoader }
} | ConvertTo-Json -Depth 6

$pasta = Join-Path $Raiz 'build\modpack'
New-Item -ItemType Directory -Force $pasta | Out-Null
$destino = Join-Path $pasta "servidor-survival-$versao.mrpack"
if (Test-Path $destino) { Remove-Item $destino }

$zip = [IO.Compression.ZipFile]::Open($destino, 'Create')
try {
    $escritor = New-Object IO.StreamWriter($zip.CreateEntry('modrinth.index.json').Open(), (New-Object Text.UTF8Encoding $false))
    $escritor.Write($indice)
    $escritor.Dispose()
    [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $jar.FullName, "overrides/mods/$($jar.Name)") | Out-Null
    $configuracoes = Join-Path $Raiz 'config-modpack'
    foreach ($arquivo in Get-ChildItem $configuracoes -Recurse -File) {
        $caminho = $arquivo.FullName.Substring($configuracoes.Length + 1).Replace('\', '/')
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $arquivo.FullName, "overrides/$caminho") | Out-Null
    }
    $origem = Join-Path $Raiz 'config-cliente'
    foreach ($arquivo in Get-ChildItem $origem -Recurse -File) {
        $relativo = $arquivo.FullName.Substring($origem.Length + 1).Replace('\', '/')
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $arquivo.FullName, "client-overrides/$relativo") | Out-Null
    }
} finally {
    $zip.Dispose()
}

Write-Output "Modpack gerado: $destino"
foreach ($mod in $Manifesto.manuais | Where-Object lado -ne 'servidor') {
    Write-Warning "Cada jogador precisa baixar $($mod.arquivo) em $($mod.pagina) e colocar na pasta mods."
}
