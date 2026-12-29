# Sistemas do mod

O que já funciona no jogo e como administrar. Os números são as propostas de `detalhes-sistemas.md` e podem ser trocados sem mexer no código.

## Para os jogadores
- Tecla **G** abre as telas: Perfil, Status, Habilidades, Classe, Mercado, Quests e Clã.
- Nível e moedas aparecem sempre à direita da hotbar.
- Clã: `/cla criar <sigla> <nome>`, `convidar`, `aceitar`, `sair`, `expulsar`, `oficial`, `lider`, `depositar`, `sacar`, `desfazer confirmar`, `coracao colocar`, `coracao remover` e `coracao evoluir`.
- Teleporte de clã: `/cla tp <jogador>` leva até um colega depois de 5 segundos parado.
- Contratos: botão na aba Quests. O autor pede itens e paga, e outro jogador entrega.
- Terreno: `/oclaims claim` reivindica a área (chunk) onde você está e `/oclaims unclaim` libera. Membros do mesmo clã têm acesso ao terreno um do outro.
- Temporada: `/temporada` mostra a semana e a dificuldade.
- Profundezas do Warden: usar um fragmento de eco na ardósia reforçada de uma cidade ancestral. Dentro da dimensão, tocar na ardósia reforçada leva de volta, sem custo.

## Regras em vigor
- **Mercado**: venda por moedas ou troca por item, taxa de 5%, prazo de 72 h. Item vencido, cancelado ou sem espaço no inventário vai para as entregas.
- **XP**: só vem de quests. Matar, minerar e entregar itens são objetivos.
- **Clã**: 20% do XP da quest vai para os outros membros ativos.
- **Cofre**: durante a guerra só aceita depósitos, para não ser esvaziado antes de o coração cair.
- **Coração**: só pode ser atacado no horário de guerra, sábado e domingo das 19h às 22h, a partir da semana 3. Se cair, o clã acaba e o atacante leva 50% do cofre. O coração pode ser quebrado mesmo dentro de um terreno protegido.
- **Limite de terreno**: cada jogador tem 25 áreas de 16 x 16 blocos. Com o coração do clã no mundo, cada membro ganha mais 15 por nível do coração, até 100 no nível 5.
- **Acima do limite**: vale para quem sai do clã ou perde o coração. O terreno continua protegido, mas o dono quase não consegue usá-lo até liberar o excesso. O jogo avisa quantas áreas faltam. Recolher o coração para mudá-lo de lugar também corta o limite na hora.
- **Contratos**: o pagamento sai do autor ao publicar e volta se o contrato for cancelado ou vencer em 72 h. A entrega é feita de uma vez, com itens sem encantamento, nome ou desgaste. Quem entrega recebe o valor menos 5%. Exige nível 5.
- **Teleporte de clã**: mover ou lutar cancela. Não funciona durante a guerra, em dimensão fechada ou com o colega em combate ou no ar. Recarga de 10 minutos, que zera se o servidor reiniciar.
- **Temporada**: cada semana deixa os monstros mais fortes e abre dimensões. Administradores passam pela trava.

## Nuvens e clima do céu
- **Situação**: as nossas nuvens estão guardadas, para melhorar o visual mais tarde. Com o ImmersiveVFX, aparecem as dele. Sem ele, as do jogo. O clima do céu continua valendo para a chuva.
- **Como ligar as nossas**: abrir o jogo com `-Dservidorsurvival.nuvens=true` nos argumentos do Java, sem o ImmersiveVFX na pasta `mods`. Com ele, as nuvens dele continuam aparecendo. O resto desta seção só vale com elas ligadas.
- **Onde aparecem**: opção Nuvens em Elaboradas. Em Rápidas ou Desligadas, o jogo fica como o original, com as nuvens em bloco e a cor normal do céu.
- **Climas**: limpo, chuva fraca, chuva forte, tempestade, neve, nevasca e tempestade de areia. Mudam as nuvens e a cor do céu e do horizonte. Não mudam a visibilidade, os monstros nem o dano.
- **Céu fechado**: fora do céu limpo, um teto contínuo e ondulado tapa o céu inteiro e desce até o horizonte, com nuvens baixas passando mais rápido embaixo dele. O horizonte fica da cor das nuvens.
- **Horizonte**: com céu limpo, nuvens grandes nascem ao longe, perto do nível do mar, para não sobrar vazio.
- **Movimento**: o vento leva as nuvens para oeste a 4 blocos por segundo. As baixas de chuva vão ao dobro disso, e as do horizonte, à metade.
- **Quando aparecem**: o Minecraft só tem chuva e trovoada. A força da chuva sai do tempo do mundo, então é igual para todos. No frio, a chuva fraca vira neve, e a forte ou com trovoada vira nevasca. No deserto e no ermo, vira tempestade de areia.
- **Ver um clima**: `/nuvens tempestade` (ou `limpo`, `chuva-fraca`, `chuva-forte`, `neve`, `nevasca`, `tempestade-de-areia`) muda só o seu céu. `/nuvens auto` volta ao normal.
- **Cores e quantidade**: ficam em `CloudWeather.java`. Tamanho, altura, vento e distância entre nuvens, em `CloudField.java`. As ondas do teto de chuva, em `clouds.vsh`.
- **Modelos**: são 42 de tempo bom, 8 baixos de chuva e a placa do teto, feitos por `python scripts/nuvens/gerar.py` (precisa de numpy, scipy e numba), que grava `clouds.bin.gz`.
- **Peso medido** em 1920 x 1080 com uma RX 6750 XT, por quadro: cerca de 0,6 ms em todos os climas. As originais gastam 0,1 ms.
- **Outros mods**: testado com Sodium 0.9.4 e Distant Horizons 3.5.0. Enquanto as nossas nuvens estão ligadas, o mod desliga as do Distant Horizons, que apareceriam por cima, e impede que ele desligue a opção Nuvens do jogador.

## Chuva, neve e areia
- **De onde vem**: as partículas são do mod Particle Rain 4.0.5 (licença MIT), que roda só no cliente. Sem ele, a chuva volta a ser a original, e o resto funciona igual.
- **Vento**: a chuva, a neve e a poeira seguem para oeste, como as nuvens, com rajadas. Quanto mais forte o clima, mais deitada cai a chuva.
- **Força**: a quantidade e o tipo das gotas seguem os climas das nuvens, com a mesma transição. `/nuvens` também muda a chuva, se estiver chovendo.
- **Cor**: as gotas usam a parte clara das nuvens, e a poeira do deserto, a cor do horizonte.
- **Onde ajustar**: vento, rajada, quantidade e poeira de cada clima ficam em `Rain.java`. As figuras são feitas por `python scripts/chuva/gerar.py` (precisa de numpy e Pillow). O resto fica no menu do próprio mod, em `/particlerain`.
- **Peso medido** em 1920 x 1080 com uma RX 6750 XT, na tempestade: o quadro inteiro levou 1,4 ms na placa de vídeo, contra 2,0 ms com a chuva original. No processador, cada tick levou cerca de 3 ms, contra 1,3 ms.
- **Atualizar o Particle Rain**: rodar `runClientGameTest`. Se um encaixe mudar de nome, o jogo abre mesmo assim, só com um aviso no log, e o teste acusa a falta do vento.

## Sombras e efeitos do ImmersiveVFX
- **O que é**: mod opcional, só no cliente, que põe sombra do terreno, raios de luz entre as folhas, névoa e espuma na praia. A versão 2.4.0 foi feita para o Minecraft 26.3, e o nosso mod a traduz na memória para a 26.2 quando o jogo abre, em cerca de meio segundo. O arquivo dele não é alterado.
- **Como instalar**: pôr `ImmersiveVFX-2.4.0-fabric.jar`, baixado da página oficial no CurseForge, na pasta `mods`. O modpack já leva `config/fabric_loader_dependencies.json`, sem o qual o Fabric recusa o mod por causa da versão. Todos os direitos são reservados: não distribuir o arquivo nem uma cópia modificada.
- **Outras versões**: a tradução só vale para a 2.4.0 na 26.2. Com outra versão, o nosso mod não mexe em nada e avisa no log.
- **Nuvens e céu**: são os dele, com estrelas cadentes à noite. A chuva continua a nossa. As nuvens seguem a opção Nuvens do jogo, e o formato e a altura ficam na configuração do mod.
- **Água**: transparente, com o fundo e os desenhos de luz visíveis de cima. O original já começa 60% opaco, e o nosso mod baixa para 28%. O ajuste está em `clearWater`, em `VfxShaders.java`.
- **Raios de luz**: só de dia. A partir do pôr do sol não nascem novos, e às 13000 os que sobraram são apagados. O mod original também cria raios de lua, que foram retirados.
- **Distant Horizons**: o terreno distante recebe o sol, a lua e as sombras do ImmersiveVFX, e escurece à noite junto com o próximo. As sombras projetadas de longe são aproximadas, porque só contam o que está na tela. Vale só com `renderingEngine = "OPEN_GL"` ou automático usando OpenGL. A névoa do ar para de aumentar onde acaba o terreno próximo, e dali em diante vale a neblina do Distant Horizons. O código está em `DistantTerrain.java`.
- **Peso do terreno distante, da água e das nuvens** em 1920 x 1080 com uma RX 6750 XT e todos os mods, por quadro: 0,35 ms para a luz distante, 0,09 ms para copiar a cena que aparece através da água e 0,07 ms para as nuvens. Não inclui o desenho da própria água nem o céu.
- **Peso da sombra medido** em 1920 x 1080 com uma RX 6750 XT e Sodium, por quadro: 2,2 ms sem sombra, 4,4 ms no modo simples com menos amostras e 6,7 ms no modo realçado.
- **O que não funciona na 26.2**: sombra de jogadores e mobs, brilho e contorno de itens encantados. À noite, a sombra deixa o terreno bem escuro.
- **Onde fica**: a tradução está em `VfxAdapter.java` e `VfxTranslator.java`. As trocas ficam em `trocas.txt`, e o que foi desligado, em `desligados.txt`. O que a 26.2 não tem está em `client/vfx`. `src/assinaturas` só serve para compilar e não vai para o jar.
- **Atualizar o Fabric Loader, o Sodium ou o Distant Horizons**: abrir o jogo com o ImmersiveVFX antes de distribuir. A tradução usa uma parte interna do Fabric, as sombras usam partes internas do Sodium, e a luz distante, do Distant Horizons.

## Twilight Forest
- **Entrada**: abre na semana 4. Antes disso o portal pode ser montado, mas quem entra vê "Esta dimensão abre na semana 4" e não passa. Administradores passam.
- **Portal**: poça de água de pelo menos 2 x 2 na superfície, com um bloco de profundidade, chão sólido e flores em volta. Jogar um diamante na água.
- **Chefes**: recebem o reforço da semana 4, de 45% de vida e 30% de dano. Com mais jogadores por perto, ganham mais vida e dão mais saque. O saque fica em um baú e inclui equipamentos de Wizards, Paladins, Rogues e Archers.
- **Forja**: os monstros da dimensão podem soltar o núcleo épico. Espadas, machados e arcos do Twilight contam como armas comuns. A bola com corrente e os cetros ficam de fora.
- **Terreno protegido**: os itens do Twilight não funcionam dentro nem ao lado do terreno de outra pessoa.
- **Morte**: os amuletos e o caixão guardam só os 36 espaços do jogo e o que está vestido. O que está nos espaços extras da mochila cai no chão.
- **Mapa**: a dimensão entra em `dimensions`, no `map.json`, como `"world_twilight_forest": "twilightforest:twilight_forest"`.

## Administração
| Comando | Efeito |
|---|---|
| `/temporada iniciar` | Começa a temporada na semana 1 |
| `/temporada semana <n>` | Pula para uma semana |
| `/survival moedas <jogador> <valor>` | Dá moedas. Valor negativo retira |
| `/survival xp <jogador> <valor>` | Dá XP |
| `/survival recarregar` | Relê os arquivos de configuração. Se um deles tiver erro, a configuração anterior continua |

Os comandos de `/survival` funcionam com o jogador desligado e também no console.

## Configuração
Na primeira partida, o servidor cria os arquivos em `servidor-local/config/servidorsurvival`. Os padrões ficam em `src/main/resources/defaults`. Mudar o padrão não altera um arquivo que já existe.

| Arquivo | Conteúdo |
|---|---|
| `progression.json` | Nível máximo, curva de XP e liberações por nível |
| `skills.json`, `classes.json`, `statuses.json` | Árvore, classes com itens iniciais e status com preços |
| `economy.json` | Saldo inicial, taxa, prazo e limites do mercado |
| `quests.json` | Quests e quantas aparecem por dia e semana |
| `clans.json` | Custo, membros, divisão de XP, coração, terreno por nível (`claimsPerLevel`) e horário de guerra |
| `contracts.json` | Nível mínimo, taxa, prazo e limites dos contratos |
| `teleport.json` | Espera, recarga e tempo de combate do teleporte de clã |
| `season.json` | Dimensões e força dos monstros em cada semana |

O limite de quem joga solo é o `maxPlayerClaims` de `config/openpartiesandclaims-server.toml`. O bônus do coração é gravado pelo nosso mod no `bonusChunkClaims` de cada jogador, então um valor posto ali à mão é substituído. Um `clans.json` criado antes do `claimsPerLevel` não dá terreno extra até receber esse campo.

## Instalação e backup
| Comando | Efeito |
|---|---|
| `.\scripts\preparar-servidor.ps1` | Monta ou atualiza `servidor-local` com os mods e o jar compilado |
| `.\scripts\gerar-modpack.ps1` | Gera o `.mrpack` dos jogadores em `build/modpack` |
| `.\scripts\backup.ps1` | Salva mundo, banco, logins e configurações em `backups`. Guarda os 14 mais recentes |

- Compilar antes com `.\gradle.ps1 build`. Para preparar ou fazer backup, o servidor precisa estar desligado.
- Mudou o jar do servidor: gerar e distribuir o modpack de novo. Versões diferentes do contrato são barradas na entrada.
- O backup contém os logins do EasyAuth. Não compartilhar.
- Restaurar: desligar o servidor, apagar `world`, `EasyAuth` e `config` de `servidor-local` e extrair o `.zip` nela.
- Temporada nova: o banco fica dentro da pasta do mundo, então um mundo novo zera tudo. Fazer backup antes.

## Limites conhecidos
- O coração pode ser cercado de blocos dentro de um terreno protegido, e o atacante não consegue abrir caminho. Precisa de uma decisão.
- Colocar e quebrar o mesmo bloco conta para quests de mineração.
- Se o processo do servidor for morto à força, os últimos instantes podem se perder. Desligar sempre com `stop`.
- Com um só atacante, o coração de nível 1 leva cerca de 5 minutos para cair (100 golpes, um a cada 3 s).

## Ainda não feito
Mapa com login e torre de vigia, boss mundial, masmorras, relíquias, recompensa por cabeça, mercador viajante, zonas corrompidas, títulos, projeto coletivo e rebirth. A maioria depende de decisões em `ideias-servidor.md`.
