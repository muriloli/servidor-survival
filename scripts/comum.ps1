$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem

$Raiz = Split-Path $PSScriptRoot
$Servidor = Join-Path $Raiz 'servidor-local'
$Manifesto = Get-Content (Join-Path $Raiz 'config-servidor\mods.json') -Raw -Encoding UTF8 | ConvertFrom-Json

function Test-ServidorLigado {
    $trava = Join-Path $Servidor 'world\session.lock'
    if (-not (Test-Path $trava)) { return $false }
    try {
        [IO.File]::Open($trava, 'Open', 'ReadWrite', 'None').Dispose()
        return $false
    } catch {
        return $true
    }
}

function Assert-ServidorDesligado {
    if (Test-ServidorLigado) { throw 'O servidor está ligado. Digite stop no console dele e tente de novo.' }
}

function Get-JarDoMod {
    $versao = (Get-Content (Join-Path $Raiz 'gradle.properties') | Select-String '^mod_version=(.+)$').Matches[0].Groups[1].Value
    $jar = Join-Path $Raiz "build\libs\servidor-survival-$versao.jar"
    if (-not (Test-Path $jar)) { throw 'O mod ainda não foi compilado. Rode .\gradle.ps1 build primeiro.' }
    return Get-Item $jar
}

function Save-Arquivo([string]$Url, [string]$Destino, [string]$Sha512) {
    if ((Test-Path -LiteralPath $Destino) -and (Get-FileHash -LiteralPath $Destino -Algorithm SHA512).Hash -eq $Sha512) { return }
    Invoke-WebRequest $Url -OutFile $Destino -UseBasicParsing
    if ((Get-FileHash -LiteralPath $Destino -Algorithm SHA512).Hash -ne $Sha512) {
        Remove-Item -LiteralPath $Destino
        throw "O arquivo baixado não confere: $Url"
    }
}
