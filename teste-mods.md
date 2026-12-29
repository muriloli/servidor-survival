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
| Create Fly | 6.0.9-3 (beta) | Máquinas funcionam no servidor e aparecem certas no cliente |
| LuckPerms | 5.5.85 | Responde aos comandos |
| Open Parties and Claims | 0.34.1 (beta) | Terreno reivindicado e liberado por comando |
| BlueMap | 5.30 | Desenha o mapa das três dimensões. Quem entrega é o nosso mod, com login |
| Arsenal | 1.5.1 | As 44 armas e escudos entram no saque, e a Forja reconhece as 41 armas. Falta testar os efeitos em combate |
| Armory | 1.5.3.003 | Um conjunto de cada classe conferido no corpo, com os mods visuais, e saque |
| Lithosphere | 1.9 | Gera o terreno só com biomas e blocos do jogo. Só no servidor |
| The Twilight Forest | 4.10.854 | Portal, trava da semana, chefes, saque, mapa e terreno protegido, com cliente real |
| Combat Roll | 3.0.1 | Rola 3 blocos e respeita a recarga de 4 s |
| Better Village | 4.0.1 | Vilas geradas. Só no servidor |
| Moog's Nether Structures | 3.2.2 | Construções geradas. Só no servidor |
| Structory | 1.3.17 | Construções geradas. Só no servidor |
| Ender Dragon Fight Remastered | 5.0.2 | Ataques novos, fase furiosa e minichefe |
| Shoulder Surfing Reloaded | 5.4.1 | Câmera, golpe e rolamento. Opcional, só no cliente |

Dependências: Spell Engine 1.10.9, Spell Power 1.6.2, Runes 1.3.2, Trinkets 4.1.1, Structure Pool API 1.3.0, Armor Model API 1.1.2, Ranged Weapon API 4.0.0, Bundle API 4.0.0, Player Animation Library 1.3.1 (beta), Cloth Config 26.2.171, Forge Config API Port 26.2.1, Lithostitched 1.8.0, Library Ferret 5.0.1 e Moog's Structure Lib 4.1.1.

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
| `config/twilightforest-common.toml` | `destructivePortalLightning = false` | O raio que abre o portal não queima a base |
| `config/twilightforest-common.toml` | `multiplayerFightAdjuster = "MORE_LOOT_AND_HEALTH"` | Chefes com mais vida e mais saque quando há vários jogadores |
| `config/twilightforest-common.toml` | `miningCoreRange`, `transformationCoreRange` e `sortingCoreRange` em 0 | Essas árvores puxam minério, trocam o bioma e movem itens entre baús sem olhar de quem é o terreno |
| `config/twilightforest-server.toml` | Desmontar só receitas do jogo e do Twilight, sem trocar ingredientes | Impede ganhar material caro desmontando itens dos outros mods |
| `config/bluemap/maps/world_twilight_forest.conf` e `config/bluemap/packs/twilight-cores` | Mapa da dimensão e cor das plantas | Sem as cores, as folhas aparecem cinzas |
| `config/bluemap/webserver.conf` | `enabled: false` | Ele mostra o mundo inteiro sem login. O nosso mod usa a mesma porta |
| `config/bluemap/core.conf` | `accept-download: true` | Baixa os recursos do jogo para desenhar o mapa |
| `config/mowziesmobs-common.toml` | Nascimento, construções e roubo do cristal desligados | Do Mowzie's Mobs, só os chefes |
| `world/datapacks/so-os-chefes-do-mowzie` | Tira receitas, conquistas, construções e itens dos chefes | Do Mowzie's Mobs, só os chefes |

`config/rpg_series/loot_equipment_v2.json` é criado pelos mods de RPG e não é versionado. Em um servidor novo, tirar dele as cinco entradas `mowziesmobs:entities/...`, para os chefes não soltarem itens desses mods.

## Arsenal e Armory
Instalados em 29/12/2026 no `servidor-local`, no perfil do Modrinth e no `.mrpack`, depois de testar em cópias.

- **Ligar o servidor duas vezes depois de instalar.** Na primeira, o Spell Engine ainda monta a lista de itens, e nada dos dois cai.
- **Warden, Naga e Lich**: o Warden existe desde a semana 1, então não solta itens dos dois mods. A Naga e o Lich também não, por decisão de 29/12/2026. As entradas `tier_5` dos três foram tiradas de `config/rpg_series/loot_equipment_v2.json`, versionado em `config-servidor`.
- **Saque medido** com um jogador matando, 80 sorteios por chefe, em itens por morte: Dragão do End 4,0; Yeti Alfa 1,3; Rainha da Neve 1,4; Hidra 0,4; Ur-Ghast 0,4; Wither 0,3. O baú da cidade do End deu 1 por baú.
- **Cajado `arsenal:unique_staff_damage_4`**: tem fogo e gelo, mas a Forja o trata como arcano, então o bônus dela não serve para as magias dele.

## Mods de RPG e construções
Testados em 28 e 29/12/2026, em mundos separados, com o servidor e o modpack montados pelos nossos scripts.

- **Ligar o servidor duas vezes depois de instalar.** Na primeira partida, o Spell Engine ainda não tem a lista de itens, e nada de Arsenal ou Armory cai.
- **Library Ferret**: vai também no cliente. Sem ela, o jogador é recusado na entrada.
- **Construções**: só aparecem em áreas ainda não exploradas. Instalar antes de criar o mundo da temporada.
- **Fortaleza do Nether**: o Moog's troca a original por uma maior, também com blazes. Para voltar à original, usar `replace_nether_fortress: false` em `config/moogs_structures.json`.
- **Teclas**: o Combat Roll usa R. O Shoulder Surfing usa o Alt esquerdo para a visão livre.
- **Tempo de geração**, medido uma vez com outros jogos abertos: 2.304 chunks do mundo normal passaram de 36 s para 47 s, e 1.024 do Nether, de 15 s para 21 s.
- **Falta testar**: com vários jogadores e junto com o Lithosphere.

## Teste com o nosso mod
Servidor com todos os mods acima e dois clientes reais, sem conta original. Tudo passou:
- Antes do `/login`, o servidor não entrega o perfil do jogador.
- Terreno protegido contra outro jogador e liberado para o colega de clã.
- Coração destruído durante a guerra dentro de um terreno protegido, com 50% do cofre para o atacante.
- Limite de terreno: sobe ao colocar e evoluir o coração, vale para o colega de clã e cai ao sair do clã, recolher o coração ou perdê-lo na guerra, mesmo com o dono desligado.
- Mapa: antes do login no jogo não há link, cada jogador recebe o próprio terreno e os chunks livres em volta, sem o terreno do vizinho. O do clã aparece ao entrar e some ao sair.
- Mapa no Brave: ele altera as cores que a página lê, e a câmera subia 256 blocos. Corrigido e testado com cores alteradas.
- Site: dois jogadores entraram com a senha do jogo, cada um viu a própria conta, e senha errada, nome inexistente e formulário de outro site foram recusados. Nenhuma senha apareceu no log.
- Loja no site: anúncios, trocas, encantamentos, contratos e preço médio conferidos, com fonte e ícones do jogo e do Archers. Sem login, nem os ícones são entregues.
- Dois jogadores comprando o mesmo anúncio ao mesmo tempo: uma cobrança e um só recebe o item.
- Classes entregam itens de Wizards, Paladins, Rogues e Archers, e o bônus de magia aparece no atributo do Spell Power.
- Teleporte de clã: chega ao colega depois de 5 s e é recusado ao mover, em combate, em recarga e em dimensão fechada.
- Árvore de 112 habilidades: os 151 bônus de atributo chegam ao personagem com o valor certo, inclusive os de magia e de arco, e os totais batem nas seis classes. Escalador sobe um bloco sem pular, e Prazo longo leva o anúncio de 72 h para 96 h.
- Forja: todas as armas de Wizards, Paladins, Rogues e Archers entram em um grupo, e os grupos recebem o bônus de 30% e as magias escolhidas. A barra do Spell Engine mostra as magias, e o Sopro de fogo escolhido na Forja foi lançado pela tecla 2 e tirou vida de um monstro. O rastro do golpe aparece com o Better Combat.
- Armas de fogo: as quatro recarregam só com a própria bala, gastam a quantia certa e causam o dano previsto, com e sem os mods de RPG. O servidor recusa arma fora da lista da classe. As seis magias do atirador acertam o alvo.
- Armaduras do atirador: as dezesseis peças têm receita, e os quatro conjuntos dão a defesa e os bônus previstos, com e sem os mods de RPG. Uma skin colorida por fora não atravessa nenhuma delas.
- Backup restaurado em outra pasta, com o servidor ligando normalmente.
- Livros de magia: sem receita da mesa, sem espaço de livro, sem conquistas dele e nenhum pergaminho em 200 baús do deserto (eram 43). A mesa colocada não abre, e um livro antigo na mão não soma magia ao cajado.

Para repetir o teste da Forja com os mods, copiar os `.jar` da RPG Series, do Better Combat e das dependências para `build/mods-rpg` e rodar `runClientGameTest` com `JAVA_TOOL_OPTIONS` igual a `"-Dfabric.addMods=<caminho da pasta>"`.

## Teste dos mods visuais e de som
Servidor e cliente separados, montados a partir do `.mrpack`, com todos os mods. O jogo abre, entra no servidor e não trava.

| Mod | Resultado |
|---|---|
| Fancy World Animations 1.3.15 | Porta e portão abrem com animação, e a lanterna balança |
| Rainbow's Foliage 2.2, com Polytone | Folhas novas em carvalho, bétula, pinheiro e cerejeira |
| Rustling Leaves 2.9.4 | Folhas e pétalas caem e ficam no chão |
| Jacaranda 1.2.0 (beta) | Contorno e brilho na espada e no peitoral encantados, junto com o golpe do Better Combat |
| Sounds 2.8.0 | Sons próprios ao trocar de item na hotbar e ao mexer no inventário |
| Living Wind: Client Edition 1.5.1 | Entra sem erro. O vento é calculado em cada cliente, e não há itens nem blocos novos. A edição completa mexe no servidor e não foi testada |
| Touch'n Motion 1.0.5, com EMF, ETF e FA+Player | O personagem estica o braço e se inclina para puxar a alavanca. O golpe do Better Combat e a pose do cajado continuam certos |
| Grassier Grass 1.4.5 | Grama 3D no estilo segmentado. Na planície, a cor média fica quase igual à do bloco, com o brilho em 0,95, e acompanha o tom da floresta e da savana. Entrou no lugar do KJ Foliage em 28/12/2026, que puxava para o amarelo e o marrom |
| Mochila, com EMF, ETF e FA+Player | O pacote refaz os braços depois do jogo, então a pose de segurar a fabricação é reaplicada pelo gancho do EMF (`ResourcePackPose`). Testar a mochila sempre com o FA+Player ligado |
| ImmersiveVFX 2.4.0 | **Não abre.** Só existe para 26.3. Forçado na 26.2, trava ao abrir |
| Immersive Sounds 0.2 | **Não funciona e ficou fora do modpack.** Usa `time query daytime`, que não existe na 26.2, e nenhum som toca. O erro também impede o jogo de carregar a tag `minecraft:tick`, usada por outros datapacks |

- O nosso perfil abre com R. A tecla era G, que o Open Parties and Claims também usa por padrão: abria a tela de grupo dele. Quem já abriu o jogo com a versão antiga continua com G até trocar em Opções > Controles.
- O ImmersiveVFX usa o pacote `com.mojang.renderpearl`, que não existe na 26.2. Não há configuração que resolva, e a licença "All Rights Reserved" não permite adaptar.
- Em 27/12/2026, todos os mods do manifesto tinham versão para a 26.3.
- Falta conferir com uma pessoa jogando: volume e qualidade dos sons, e o desempenho em partida longa.

## Teste da mochila (28/12/2026)
- Cliente com 37 mods do modpack, Trinkets, Better Combat, Spell Engine, Sodium e ImmediatelyFast entre eles: abrir, mover, dividir, juntar, vestir, fabricar, buscar receita, organizar, morrer e reabrir o mundo.
- Cópia do servidor local, sem EasyAuth, BlueMap e Simple Voice Chat: entrar pela rede, mover itens nos espaços extras, sair, entrar de novo e organizar.
- Ficaram fora do cliente nesse teste: Distant Horizons, Dynamic FPS e Simple Voice Chat.
- Tamanhos conferidos por foto: 854 x 480, 1366 x 650, 1366 x 768, 1920 x 1080 e 2560 x 1440.

## Desempenho
Medido em 27/12/2026 neste PC, em 1080p, com dois jogos abertos e um medido por vez. A diferença entre as colunas vale mais que o número em si, que muda em outro PC.

| Comparação | Antes | Depois |
|---|---|---|
| Mods de otimização, nível Leve, com 120 bichos perto | 614 fps | 1.017 fps |
| O mesmo, com 240 bichos perto | 369 fps | 704 fps |
| Mods de otimização, com todos os efeitos, na floresta | 310 fps | 327 fps |
| Luz colorida do Polytone desligada | 314 fps | 469 fps |
| Distant Horizons ajustado | 291 fps | 351 fps |
| Lithium, FerriteCore e ScalableLux no servidor, com 1.196 criaturas | 12,3 ms por ciclo | 8,1 ms por ciclo |

Níveis da aba Vídeo na mesma floresta, com um jogo aberto e sem bichos. Os números oscilam de uma rodada para outra, então valem como ordem de grandeza.

| Nível | fps |
|---|---|
| Leve | acima de 1.800 |
| Médio | cerca de 2.000 |
| Alto | 500 a 770 |
| Máximo | 195 a 240 |

- Neste PC, Leve e Médio empatam. A diferença deve aparecer em placa de vídeo fraca, que ainda não foi testada.
- Folhas caindo pesam quase como a grama leve, por causa das que ficam no chão. Por isso entram só no Alto.
- Mods de otimização: Sodium 0.9.4, ImmediatelyFast 1.16.6, Entity Culling 1.12.3, FerriteCore 9.0.0, Lithium 0.25.3, ScalableLux 0.2.1 e Dynamic FPS 3.11.11. O Dynamic FPS só age com a janela fora de foco, então ficou fora das medições. A memória usada não mudou.
- Polytone: calculava luz colorida a cada quadro sem nenhum pacote usar. `colored_lights_backend` em `off` não muda a imagem. Religar se entrar um pacote com luz colorida.
- Distant Horizons 3.5.0: o motor padrão não desenha o terreno distante junto dos nossos mods, só o `OPEN_GL`. Mesmo ajustado, é pesado: 797 fps desligado contra 351 ligado. Por isso só o nível Máximo o liga.
- Grama 3D (Grassier Grass): o que mais pesa é o raio. Medido em 28/12/2026 em janela pequena, só com a grama e 8 chunks: raio de 160 blocos (padrão do mod) com cerca de 260 fps, 128 com 400, 64 com 775 e desligada com 3.100. No nível Máximo com todos os mods, 128 deu 247 e 96 deu 305. Por isso o Alto usa 64 e o Máximo usa 96. É mais pesada que o KJ Foliage, e as tabelas acima ainda são dele.
- Ao medir fps sem mexer no jogo, mudar o limite de inatividade para "Minimizado". No padrão, o Minecraft trava em 30 fps depois de 1 minuto parado.
- Sodium (Polyform Shield), Entity Culling (tr7zw Protective License) e Polytone (Supplementaries Team License) não podem ser modificados e redistribuídos livremente. Usar só pelo link oficial.
- Distant Horizons no servidor: não está instalado. Sem ele, cada jogador só vê ao longe o que já visitou. Para o servidor enviar o terreno, seria preciso liberar `distant_horizons:msg` antes do login no EasyAuth.

## Modpack dos jogadores
`.\scripts\gerar-modpack.ps1` cria o `.mrpack` com 44 mods e dois pacotes de recursos por link oficial, mais o nosso jar, os jars de `mods-adaptados` e as configurações de `config-modpack` e `config-cliente`. O campo `lado` de `config-servidor/mods.json` define onde cada um entra: EasyAuth, LuckPerms e BlueMap ficam só no servidor, e os mods visuais, o Sounds e o Particle Rain só no cliente. Ele substitui o modpack de teste 0.1.0, que não tem o nosso mod e não entra mais no servidor.

1. Ligar o servidor com `.\iniciar-servidor.ps1`.
2. No Modrinth App, importar o arquivo `.mrpack` e abrir a instância.
3. Em Opções > Pacotes de recursos, ativar o Rainbow's Foliage e o FA+Player. Sem o FA+Player, o Touch'n Motion não anima o personagem.
4. Em Multijogador, conectar em `127.0.0.1`.
5. Sem conta original, usar `/register senha senha` na primeira vez e `/login senha` nas seguintes.
6. Para virar administrador, digitar `op SeuNome` no console do servidor.

O ImmersiveVFX 2.4.0 é opcional e também precisa ser baixado à mão, só para o cliente. O modpack já leva o arquivo de configuração que ele exige.

Testado em 28/12/2026 com os 42 mods do perfil do cliente, e também sem Distant Horizons, sem Sodium, sem ImmersiveVFX e sem nenhum dos três. O jogo abriu e desenhou o mundo em todos os casos.

Sombra de jogadores e mobs e luz na grama: testadas em 28/12/2026 com todos os mods do perfil, e também sem ImmersiveVFX e sem Grassier Grass. O Polytone muda a conta da luz da grama, e o nosso mod já conta com isso.

O Twilight Forest não pode ser incluído por link, porque o formato não aceita o CurseForge, nem copiado, porque a arte e os sons têm todos os direitos reservados. Cada jogador baixa o arquivo na [página oficial](https://www.curseforge.com/minecraft/mc-mods/the-twilight-forest/files/10175134) e coloca na pasta `mods`. A versão testada está em `manuais`, no `mods.json`, e os scripts avisam se ela faltar.

O Create precisa estar nos dois lados ou em nenhum. Com ele só no cliente, o jogador cai com "Failed to decode packet set_entity_data" perto de criaturas do Twilight.

## Atenção
- O Create Fly é o Create para Fabric na 26.2. O Create Aeronautics não tem versão para a 26.2: o oficial só existe na 1.21.1 com NeoForge.
- O Open Parties and Claims 0.34.1 traz desligada a proteção contra o Create. Quem protege os terrenos é o nosso mod (`compat/MachineClaims`), então não use o Create com uma versão do nosso mod sem essa proteção. Ao atualizar o Create, confira se o jogo abre: se um ponto da proteção não encaixar, ele para na abertura em vez de ficar desprotegido.
- O Create só no cliente derrubava o jogador perto de criaturas do Twilight Forest, com "Failed to decode packet set_entity_data". O nosso mod conserta isso no cliente (`FabricEntityDataRegistryMixin`). Quando o Create for para o servidor, cliente e servidor precisam da mesma versão do nosso mod.
- Com a voz liberada antes do login, quem ainda não digitou a senha já se conecta ao chat de voz.
- Quem não tem conta precisa usar um nome que não pertença a uma conta original. Se pertencer, o jogo só mostra "Disconnected" ou sessão inválida.
- O EasyAuth grava se o nome é original na primeira entrada. O ajuste acima precisa estar ativo antes de abrir o servidor.
- Os itens `aeternium` de Paladins e Rogues só existem com o mod BetterEnd.
- Wizards, Paladins, Rogues, Archers, Runes, Better Combat e Simple Voice Chat têm todos os direitos reservados. No modpack, apontar para o download oficial em vez de copiar os arquivos.
