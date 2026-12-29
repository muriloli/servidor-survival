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
| The Twilight Forest | 4.10.854 | Portal, trava da semana, chefes, saque, mapa e terreno protegido, com cliente real |
| BlueMap | 5.30 | Mapa das três dimensões em http://127.0.0.1:8100 |

Dependências: Spell Engine 1.10.9, Spell Power 1.6.2, Runes 1.3.2, Trinkets 4.1.1, Structure Pool API 1.3.0, Armor Model API 1.1.2, Ranged Weapon API 4.0.0, Bundle API 4.0.0, Player Animation Library 1.3.1 (beta), Cloth Config 26.2.171 e Forge Config API Port 26.2.1.

## Falta testar
- The Twilight Forest com jogadores: lutas completas com os chefes, principalmente Lich e Hydra, e o reforço de vida com mais de uma pessoa.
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
| `config/twilightforest-common.toml` | `destructivePortalLightning = false` | O raio que abre o portal não queima a base |
| `config/twilightforest-common.toml` | `multiplayerFightAdjuster = "MORE_LOOT_AND_HEALTH"` | Chefes com mais vida e mais saque quando há vários jogadores |
| `config/twilightforest-common.toml` | `miningCoreRange`, `transformationCoreRange` e `sortingCoreRange` em 0 | Essas árvores puxam minério, trocam o bioma e movem itens entre baús sem olhar de quem é o terreno |
| `config/twilightforest-server.toml` | Desmontar só receitas do jogo e do Twilight, sem trocar ingredientes | Impede ganhar material caro desmontando itens dos outros mods |
| `config/bluemap/maps/world_twilight_forest.conf` e `config/bluemap/packs/twilight-cores` | Mapa da dimensão e cor das plantas | Sem as cores, as folhas aparecem cinzas |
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

O Twilight Forest não pode ser incluído por link, porque o formato não aceita o CurseForge, nem copiado, porque a arte e os sons têm todos os direitos reservados. Cada jogador baixa o arquivo na [página oficial](https://www.curseforge.com/minecraft/mc-mods/the-twilight-forest/files/10175134) e coloca na pasta `mods`. A versão testada está em `manuais`, no `mods.json`, e os scripts avisam se ela faltar.

O Create precisa estar nos dois lados ou em nenhum. Com ele só no cliente, o jogador cai com "Failed to decode packet set_entity_data" perto de criaturas do Twilight.

## Atenção
- Com a voz liberada antes do login, quem ainda não digitou a senha já se conecta ao chat de voz.
- Quem não tem conta precisa usar um nome que não pertença a uma conta original. Se pertencer, o jogo só mostra "Disconnected" ou sessão inválida.
- O EasyAuth grava se o nome é original na primeira entrada. O ajuste acima precisa estar ativo antes de abrir o servidor.
- Os itens `aeternium` de Paladins e Rogues só existem com o mod BetterEnd.
- Wizards, Paladins, Rogues, Archers, Runes, Better Combat e Simple Voice Chat têm todos os direitos reservados. No modpack, apontar para o download oficial em vez de copiar os arquivos.
