# Teste dos mods prontos (27/12/2026)

Servidor local em `servidor-local/` (fora do Git), com Minecraft 26.2, Fabric Loader 0.20.1 e Java 25.
Para ligar: `.\iniciar-servidor.ps1`. Para desligar: `stop` no console.

## Resultado
Os mods abaixo sobem juntos no servidor, sem conflito e sem erro causado por eles. Partida em 10 a 12 s.
Um cliente com o modpack de teste também abriu e entrou no servidor, sem conta original.

| Mod | Versão | Conferido |
|---|---|---|
| Fabric API | 0.161.2 | Carrega |
| Wizards | 3.1.3.003 | Item equipado no jogador, com bônus de magia |
| Paladins & Priests | 3.1.3.003 | Item equipado no jogador |
| Rogues & Warriors | 3.1.3.003 | Item equipado em um mob |
| Archers | 3.1.3.003 | Item equipado em um mob |
| Better Combat | 3.2.2 | Carrega no servidor e no cliente, falta testar em combate |
| Simple Voice Chat | 2.6.28 (beta) | Jogador conecta à voz, falta testar o áudio |
| EasyAuth | 3.5.3 | Aceita nome sem conta, exige conta para nome original, `/login` funciona |
| LuckPerms | 5.5.85 | Responde aos comandos |
| Open Parties and Claims | 0.34.1 (beta) | Terreno reivindicado e liberado por comando |
| BlueMap | 5.30 | Mapa das três dimensões em http://127.0.0.1:8100 |
| Lithosphere | 1.9 | Gera o terreno só com biomas e blocos do jogo. Só no servidor |

Dependências: Spell Engine 1.10.9, Spell Power 1.6.2, Runes 1.3.2, Trinkets 4.1.1, Structure Pool API 1.3.0, Armor Model API 1.1.2, Ranged Weapon API 4.0.0, Bundle API 4.0.0, Player Animation Library 1.3.1 (beta), Cloth Config 26.2.171, Forge Config API Port 26.2.1 e Lithostitched 1.8.0.

## Geração de terreno
Lithosphere testado em 28/12/2026, num mundo novo e separado, com os outros mods. A coluna "Padrão" usou a mesma seed sem ele.

| Medida | Padrão | Lithosphere |
|---|---|---|
| Altura máxima para construir | 320 | 512 |
| Criar o mundo | 3 s | 68 s |
| Gerar uma área de 2.304 chunks | 43 s | 81 s |
| `/locate biome` | 0,2 a 4,3 s | Passa de 60 s e derruba o servidor |
| `/locate structure` do monumento | 1,3 s | 5 a 29 s |
| `/locate structure` de vila, fortaleza e cidade ancestral | 0,1 a 5,4 s | 0,1 a 6,7 s |

- Um cliente sem o Lithosphere entrou no mundo normalmente.
- Conferido em 3.679 chunks gerados: nenhum bioma ou bloco de fora do Minecraft.
- Oceano: o Lithosphere sozinho cobre em média 44% do mapa (12% a 61%, conforme a seed), contra 29% do padrão. O arquivo `smaller_oceans.json` do nosso mod baixa para 21% e mantém praias e mar fundo. Medido em 5 seeds, num raio de 12 mil blocos. Sem o Lithosphere, o arquivo é ignorado.
- Seed sugerida: `1045308`. Sem oceano num raio de 3 mil blocos do centro, 19% no total. Só dá esse mapa com o ajuste acima.
- Só vale para chunks novos. Num mundo já explorado, aparecem cortes na divisa.
- Lithostitched: usar a 1.8.0. Os arquivos 2.0 são para a 26.3 em diante.

## Falta testar
- Lithosphere com jogadores explorando ao mesmo tempo.
- The Twilight Forest: baixar `twilightforest-fabric-26.2.0-4.10.854.jar` na página oficial do CurseForge e colocar em `servidor-local/mods`.
- Com uma pessoa jogando: lançar magias, animações de combate, áudio da voz e telas dos outros mods.
- Importar o `.mrpack` no Modrinth App.
- Memória com jogadores. Sem ninguém online, o processo usou 2,4 GB.

## Configurações alteradas
Versionadas em `config-servidor` e aplicadas por `.\scripts\preparar-servidor.ps1`.

| Arquivo | Ajuste | Motivo |
|---|---|---|
| `server.properties` | `online-mode=true` | O EasyAuth precisa disso para reconhecer contas originais. Quem não tem conta entra mesmo assim |
| `server.properties` | `server-ip=127.0.0.1` | Só este PC acessa |
| `config/EasyAuth/extended.conf` | `prevent-offline-players-with-online-usernames=true` | Impede entrar sem conta usando o nome de uma conta original |
| `config/EasyAuth/extended.conf` | `allowed-custom-packets=["voicechat:request_secret"]` | Sem isso, o EasyAuth descarta o pedido de voz feito antes do login e a voz não conecta |
| `config/openpartiesandclaims-server.toml` | `permissionSystem = "luck_perms"` e `primaryPartySystem = "servidorsurvival"` | Usa as permissões do LuckPerms e os clãs do nosso mod |
| `config/openpartiesandclaims-server.toml` | `maxPlayerClaims = 25` | Limite de quem joga solo. O coração do clã soma o resto |
| `config/openpartiesandclaims-server.toml` | `break$servidorsurvival:clan_heart` em `forcedBlockProtectionExceptionList` | Permite atacar o coração dentro de um terreno protegido |
| `config/voicechat/voicechat-server.properties` | `bind_address=127.0.0.1` | Sem isso, a voz abriu em todas as redes, apesar do `server-ip` |
| `config/bluemap/webserver.conf` | `ip: "127.0.0.1"` | Só este PC acessa |
| `config/bluemap/core.conf` | `accept-download: true` | Baixa os recursos do jogo para desenhar o mapa |

## Teste com o nosso mod
Servidor com todos os mods acima e dois clientes reais, sem conta original. Tudo passou:
- Antes do `/login`, o servidor não entrega o perfil do jogador.
- Terreno protegido contra outro jogador e liberado para o colega de clã.
- Coração destruído durante a guerra dentro de um terreno protegido, com 50% do cofre para o atacante.
- Limite de terreno: sobe ao colocar e evoluir o coração, vale para o colega de clã e cai ao sair do clã, recolher o coração ou perdê-lo na guerra, mesmo com o dono desligado.
- Dois jogadores comprando o mesmo anúncio ao mesmo tempo: uma cobrança e um só recebe o item.
- Classes entregam itens de Wizards, Paladins, Rogues e Archers, e o bônus de magia aparece no atributo do Spell Power.
- Teleporte de clã: chega ao colega depois de 5 s e é recusado ao mover, em combate, em recarga e em dimensão fechada.
- Backup restaurado em outra pasta, com o servidor ligando normalmente.

## Modpack dos jogadores
`.\scripts\gerar-modpack.ps1` cria o `.mrpack` com 20 mods por link oficial e o nosso jar. O Particle Rain vai só para os jogadores. EasyAuth, LuckPerms e BlueMap ficam só no servidor. Ele substitui o modpack de teste 0.1.0, que não tem o nosso mod e não entra mais no servidor.

1. Ligar o servidor com `.\iniciar-servidor.ps1`.
2. No Modrinth App, importar o arquivo `.mrpack` e abrir a instância.
3. Em Multijogador, conectar em `127.0.0.1`.
4. Sem conta original, usar `/register senha senha` na primeira vez e `/login senha` nas seguintes.
5. Para virar administrador, digitar `op SeuNome` no console do servidor.

O ImmersiveVFX 2.4.0 é opcional e também precisa ser baixado à mão, só para o cliente. O modpack já leva o arquivo de configuração que ele exige.

Testado em 28/12/2026 com os 42 mods do perfil do cliente, e também sem Distant Horizons, sem Sodium, sem ImmersiveVFX e sem nenhum dos três. O jogo abriu e desenhou o mundo em todos os casos.

O Twilight Forest não pode ser incluído por link, porque o formato não aceita o CurseForge. Ele precisa ser colocado à mão na pasta `mods` do cliente e do servidor.

## Atenção
- Com a voz liberada antes do login, quem ainda não digitou a senha já se conecta ao chat de voz.
- Quem não tem conta precisa usar um nome que não pertença a uma conta original. Se pertencer, o jogo só mostra "Disconnected" ou sessão inválida.
- O EasyAuth grava se o nome é original na primeira entrada. O ajuste acima precisa estar ativo antes de abrir o servidor.
- Os itens `aeternium` de Paladins e Rogues só existem com o mod BetterEnd.
- Wizards, Paladins, Rogues, Archers, Runes, Better Combat e Simple Voice Chat têm todos os direitos reservados. No modpack, apontar para o download oficial em vez de copiar os arquivos.
