# Sistemas do mod

O que já funciona no jogo e como administrar. Os números são as propostas de `detalhes-sistemas.md` e podem ser trocados sem mexer no código.

## Para os jogadores
- Tecla **R** abre o livro no capítulo em que ele estava: Perfil, Status, Árvore, Classe, Forja, Mercado, Quests, Clã e Mapa. As fitas das bordas e as setas do teclado trocam de capítulo, e R ou Esc fecha. Um clique durante a animação pula para a página.
- Tecla **M** abre o livro direto no Mapa, e M de novo fecha. Depois do mapa, o R volta ao capítulo de antes dele. As duas teclas podem ser trocadas nos controles do jogo. No chat de voz, silenciar o microfone passa de M para **J**, a não ser que o jogador já tenha escolhido outra tecla.
- Mapa: arrastar move, a roda aproxima, o botão direito anota um lugar com nome e desenho, e um clique na anotação muda ou apaga. Clicar na rosa dos ventos volta para onde você está.
- Vídeo, no livro: quatro níveis de gráficos, do Leve ao Máximo, e um botão para cada efeito. Muda com o jogo aberto e só no computador de quem mexeu.
- Tecla **E** abre a mochila, que ocupa a tela toda no lugar do inventário do jogo. São 121 espaços: 9 da barra e 112 da mochila, em 4 páginas. A roda do mouse, as setas brancas e PageUp e PageDown passam as páginas, e os ícones de cima (ou A e D) filtram por categoria.
- Na mochila, **H** mostra todos os comandos, **O** organiza por categoria sem mexer na barra e **T** busca uma receita. O livro verde abre as receitas de 2 por 2. A seta ao lado do capacete mostra os espaços do Trinkets. Arrastar no fundo gira o personagem, que segura o que está nos espaços de fabricação e depois o item pronto.
- Nível e moedas aparecem sempre à direita da hotbar.
- Forja: a página do livro leva até ela. Arrastar a arma e o núcleo da barra (ou clicar neles), escolher um poder e bater três vezes.
- Clã: `/cla criar <sigla> <nome>`, `convidar`, `aceitar`, `sair`, `expulsar`, `oficial`, `lider`, `depositar`, `sacar`, `desfazer confirmar`, `coracao colocar`, `coracao remover` e `coracao evoluir`.
- Teleporte de clã: `/cla tp <jogador>` leva até um colega depois de 5 segundos parado.
- Contratos: botão na aba Quests. O autor pede itens e paga, e outro jogador entrega.
- Terreno: `/oclaims claim` reivindica a área (chunk) onde você está e `/oclaims unclaim` libera. Membros do mesmo clã têm acesso ao terreno um do outro.
- Site: http://127.0.0.1:8100, com o nome e a senha do jogo. `/mapa` mostra no chat um link que entra sem senha.
- Temporada: `/temporada` mostra a semana e a dificuldade.
- Profundezas do Warden: usar um fragmento de eco na ardósia reforçada de uma cidade ancestral. Dentro da dimensão, tocar na ardósia reforçada leva de volta, sem custo.

## Regras em vigor
- **Mercado**: venda por moedas ou troca por item, taxa de 5%, prazo de 72 h. Item vencido, cancelado ou sem espaço no inventário vai para as entregas.
- **Mochila**: os 85 espaços extras ficam no próprio inventário do jogador, salvos com ele. O que é coletado enche primeiro os espaços do jogo e depois os extras. Ao morrer, tudo cai no chão, a não ser com `keep_inventory`. Quests, contratos e trocas contam e gastam o que está nos extras. No criativo vale a tela do jogo.
- **XP**: só vem de quests. Matar, minerar e entregar itens são objetivos.
- **Clã**: 20% do XP da quest vai para os outros membros ativos.
- **Cofre**: durante a guerra só aceita depósitos, para não ser esvaziado antes de o coração cair.
- **Coração**: só pode ser atacado no horário de guerra, sábado e domingo das 19h às 22h, a partir da semana 3. Se cair, o clã acaba e o atacante leva 50% do cofre. O coração pode ser quebrado mesmo dentro de um terreno protegido.
- **Limite de terreno**: cada jogador tem 25 áreas de 16 x 16 blocos. Com o coração do clã no mundo, cada membro ganha mais 15 por nível do coração, até 100 no nível 5.
- **Acima do limite**: vale para quem sai do clã ou perde o coração. O terreno continua protegido, mas o dono quase não consegue usá-lo até liberar o excesso. O jogo avisa quantas áreas faltam. Recolher o coração para mudá-lo de lugar também corta o limite na hora.
- **Mapa do livro**: cada jogador desenha o seu ao andar. O que está a até 8 chunks entra no papel, a parte mais nova fica a lápis e o que nunca foi visto continua em branco. No Nether e em outras dimensões com teto, vale o andar em que o jogador está e 3 chunks em volta.
- **O que o mapa do livro marca**: vilas (pelo sino), portais e cidades ancestrais que o jogador viu de perto, onde ele renasce, onde morreu por último, o caminho andado desde que chegou à dimensão, o terreno e o coração do clã e os colegas na mesma dimensão. Outros jogadores não aparecem.
- **Onde o mapa do livro fica**: no computador do jogador, em `servidorsurvival/maps` dentro da pasta do jogo, separado por mundo e dimensão. O servidor só envia o que é dele ou do clã. Trocar de computador começa um mapa novo.
- **Mapa do site**: mostra o terreno do jogador e dos colegas de clã, mais 8 chunks em volta (`surroundingChunks`). O resto nem é enviado ao navegador.
- **Vizinhos no mapa do site**: o terreno de outro jogador dentro dessa distância fica preto. Uma base sem terreno reivindicado aparece. Só o jogador e os colegas são marcados; um estranho não aparece, isso fica para a torre de vigia.
- **Árvore de habilidades**: a página do livro mostra o ramo da classe e abre a árvore toda, que ocupa a tela inteira. Arrastar move, a roda do mouse aproxima e um clique em uma habilidade acesa aprende. Apontar para uma distante acende o caminho e mostra os pontos e o nível que faltam.
- **Site**: depois do login, mostra nível, moedas, base, clã, quests, temporada, novidades da loja, ranking, extrato e quem está online.
- **Loja no site**: em `/loja`, com anúncios, contratos e preço médio dos últimos 30 dias, busca, categorias e ordem. Só consulta: comprar, vender e entregar continuam no jogo.
- **Privacidade no site**: saldo, extrato, base e coração só aparecem para o dono ou o próprio clã. Nível, quests concluídas, anúncios, contratos e quem está online aparecem para todos que entram.
- **Login do site**: a senha é conferida pelo EasyAuth e não é guardada nem escrita no log. Cinco erros travam o nome por 5 minutos. O link do `/mapa` serve uma vez, vale 5 minutos e também atende quem usa conta original e não tem senha. A sessão dura 24 horas e acaba ao reiniciar o servidor.
- **Contratos**: o pagamento sai do autor ao publicar e volta se o contrato for cancelado ou vencer em 72 h. A entrega é feita de uma vez, com itens sem encantamento, nome ou desgaste. Quem entrega recebe o valor menos 5%. Exige nível 5.
- **Teleporte de clã**: mover ou lutar cancela. Não funciona durante a guerra, em dimensão fechada ou com o colega em combate ou no ar. Recarga de 10 minutos, que zera se o servidor reiniciar.
- **Temporada**: cada semana deixa os monstros mais fortes e abre dimensões. Administradores passam pela trava.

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
| `forge.json` | Bônus, preço e nível de cada raridade, grupos de armas, poderes e quedas dos núcleos |
| `teleport.json` | Espera, recarga e tempo de combate do teleporte de clã |
| `map.json` | Endereço, porta e tempos do site, e distância em volta do terreno (`surroundingChunks`, de 0 a 32) no mapa. Só vale depois de reiniciar |
| `season.json` | Dimensões e força dos monstros em cada semana |

O limite de quem joga solo é o `maxPlayerClaims` de `config/openpartiesandclaims-server.toml`. O bônus do coração é gravado pelo nosso mod no `bonusChunkClaims` de cada jogador, então um valor posto ali à mão é substituído. Um `clans.json` criado antes do `claimsPerLevel` não dá terreno extra até receber esse campo.

## Gráficos
O capítulo Vídeo do livro é só do cliente: não envia nada ao servidor. Os níveis ficam em `GraphicsPreset` e os efeitos em `GraphicsFeature`.

| Nível | Chunks | O que liga |
|---|---|---|
| Leve | 6 | Nenhum efeito, poucas partículas, sem nuvens |
| Médio | 8 | Copas das árvores e vento |
| Alto | 8 | O Médio, mais folhas caindo e grama 3D leve |
| Máximo | 12 | Tudo, com grama 3D completa e terreno distante de 128 chunks |

- Cada opção é gravada na configuração do próprio mod (KJ Foliage, Living Wind, Rustling Leaves, Distant Horizons) ou na lista de pacotes de recursos. Sem o mod instalado, o botão fica apagado.
- Ligar ou desligar as copas recarrega as texturas, o que leva de 10 a 20 segundos.
- `config-modpack` guarda as configurações que vão no modpack. Atualizar o modpack devolve o terreno distante para desligado.
- As classes usadas são internas dos mods: conferir ao atualizar cada um.

## Site e mapa
- O código fica em `site`: `SiteServer` cuida do login e das rotas, `PanelReader` monta o painel e `MapPages` entrega o mapa. As páginas ficam em `src/main/resources/site`.
- A fonte (`PixelFont`) e os ícones dos itens (`ItemIcons`) são feitos pelo servidor com os arquivos do cliente que o BlueMap baixa da Mojang (`bluemap/minecraft-client-<versão>.jar`) e com os dos mods. Nada da Mojang fica no repositório. Sem esse arquivo, o site usa a fonte do sistema e a primeira letra do item.
- Baús, estandartes, cabeças, escudo e vasos aparecem com a letra, porque o jogo os desenha por código.
- Os nomes dos itens em português vêm de `config/servidorsurvival/pt_br.json`, que o `preparar-servidor.ps1` baixa da Mojang. Sem o arquivo, saem em inglês. Ao trocar a versão do jogo, atualizar `idioma` em `config-servidor/mods.json`.
- A conferência de senha usa classes internas do EasyAuth (`LoginCompat`): conferir ao atualizar o mod.
- O BlueMap desenha o mundo e o nosso mod entrega as páginas. O servidor web do BlueMap (`config/bluemap/webserver.conf`) precisa ficar com `enabled: false`, porque ele mostra o mundo inteiro sem login.
- Uma mudança no mundo leva um ou dois minutos para aparecer.
- Só aparece o que já foi explorado: chunk nunca visitado fica preto.
- De muito longe, um terreno pequeno some: cada ponto da imagem passa a valer 25 blocos.
- `src/main/resources/site/mapa.js` corrige a altura da câmera na página do BlueMap. Ele troca a função `terrainHeightAt`: conferir se ainda existe ao atualizar o BlueMap.
- Para abrir aos amigos, colocar um endereço com HTTPS na frente (proxy no VPS) e usar esse endereço no `publicUrl`. Sem HTTPS, fora deste computador, o site não aceita senha: só o link do `/mapa`. Manter `address` em `127.0.0.1`.

## Árvore de habilidades
- `SkillTreeLayout` calcula as posições com os ramos e os requisitos do `skills.json`: habilidade nova aparece sozinha no desenho. As do mesmo passo ficam lado a lado, na ordem do arquivo.
- São 112 habilidades: 13 em cada ramo geral, com três caminhos, e 10 em cada classe, com dois caminhos e uma ponte. Um personagem alcança 62, que custam 193 pontos, e tem 69 no nível 70. A tabela completa está em `proposta-arvore.md`.
- `requires` lista os caminhos até a habilidade, e basta ter uma delas. `drawback` é o texto da desvantagem, que aparece em vermelho; o efeito negativo vai em `effects`.
- Quem não leva a nenhuma outra é mestre, e quem só leva a mestres é notável. O desenho destaca as duas.
- Vantagens das regras do servidor (`perk`): `market_fee`, `market_listings`, `listing_hours`, `contract_fee` e `quest_money`.
- A migração `008_skill_paths.sql` devolve uma vez os pontos de todos. O `skills.json` do servidor não é trocado sozinho: apagar `config/servidorsurvival/skills.json` antes de ligar com a versão nova, para o mod criar o arquivo atual.
- Sem armadura vestida, a desvantagem de armadura não aparece, porque o jogo não deixa o valor ficar abaixo de zero.
- O ícone de cada habilidade vem do primeiro bônus dela, em `SkillIcons`. Um bônus sem ícone aparece como estrela do Nether.
- As imagens em `textures/gui/skills` foram criadas para este mod.

## Forja
Cada arma sobe seis raridades. Cada uma pede o núcleo dela, moedas e nível, e deixa escolher um poder, que não muda depois.

| Raridade | Bônus | Moedas | Nível | Onde cai o núcleo |
|---|---|---|---|---|
| Comum | 3% | 200 | 10 | Monstros do Overworld (1%) |
| Incomum | 6% | 600 | 15 | Monstros do Nether (0,8%) |
| Raro | 10% | 1.500 | 25 | Monstros das Profundezas do Warden (1%) |
| Épico | 15% | 3.000 | 40 | Monstros do Twilight (0,6%), guardião ancião (50%) e evocador (5%) |
| Lendário | 22% | 6.000 | 55 | Enderman (0,3%) e shulker (3%) no The End, e dragão (100%) |
| Mítico | 30% | 10.000 | 65 | Da semana 6 em diante: Warden (25%), Wither (50%) e dragão (100%) |

- Comum, raro e lendário dão um efeito. Incomum, épico e mítico dão uma magia.
- São oito grupos de armas, cada um com as próprias opções: guerreiro, paladino, ladino, arqueiro, fogo, gelo, arcano e sacerdote. Vale o primeiro grupo de `weapons` que reconhecer o item.
- O bônus e os poderes só valem com a arma na mão principal e seguem o `forge.json` atual, também nas armas já forjadas. Poder apagado do arquivo deixa de valer.
- As magias entram no componente `spell_engine:spell_container`, somadas às que o item já tem. Sem o Spell Engine, os efeitos funcionam e as magias não.
- `ForgeService` valida e cobra. Se o banco recusar, a arma e o núcleo voltam. `ForgeCombat` aplica os efeitos no dano.
- As magias próprias (`reserva`, `eco` e `manto_frio`) ficam em `data/servidorsurvival/spell`.

### Livros de magia
- Saíram: as magias vêm só da Forja. Cajados e varinhas mantêm a magia de fábrica.
- O pacote interno `no_spell_books` tira a receita da mesa, o espaço do livro e as conquistas que dependiam dele. `SpellBooks` tira os pergaminhos dos baús e impede o uso de mesas já colocadas.
- Quem tinha um livro no espaço próprio recebe ele de volta no inventário ao entrar.

### Aura
- Aparece na Forja, na mão e no ataque, em volta do modelo real do item. Os outros jogadores também veem, até 40 blocos.
- Do comum ao raro é só a cor. No épico entram o movimento do poder e o rastro do golpe. Do lendário em diante, também brasas, reflexo na lâmina e um anel ao acertar.
- Correndo, do épico em diante a arma deixa um rastro no caminho: cerca de 3 blocos no épico, 5 no lendário e 7 no mítico, com o desenho do poder escolhido. O dono só vê o próprio rastro em terceira pessoa.
- A partir do épico, clicar em um poder na Forja escolhe o movimento da aura.
- `AuraField` simula, `AuraTrail` guarda o rastro da corrida, `ItemShape` lê o modelo do item e `HandAuras` desenha na mão. Com a arma colada na câmera, os efeitos encolhem até o contorno para não tapar a visão.
- Em primeira pessoa a aura é desenhada atrás da arma, com células menores. Assim o contorno acompanha a borda sem vãos e nunca passa por cima da lâmina.
- O golpe é percebido pela velocidade da arma, porque o Better Combat usa animação própria.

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
- Baú, bancada, fornalha e as outras telas do jogo mostram só os 36 espaços de sempre. Para guardar em um baú o que está nos extras, é preciso trazer antes para a primeira página ou para a barra.
- Na aba de venda do mercado também só aparecem os 36 espaços do jogo.
- Voltar a uma versão do mod sem a mochila apaga o que estiver nos espaços extras. Esvaziar as páginas 2, 3 e 4 antes, ou restaurar um backup.
- O cliente e o servidor precisam da mesma versão do mod, porque a mochila mudou as mensagens entre eles.
- O núcleo épico depende do Twilight Forest para cair de monstros comuns. Sem ele, só de guardião ancião e evocador.
- Livros e pergaminhos de magia que já existiam continuam no inventário, sem efeito. No criativo eles ainda aparecem na lista de itens.
- O coração pode ser cercado de blocos dentro de um terreno protegido, e o atacante não consegue abrir caminho. Precisa de uma decisão.
- Colocar e quebrar o mesmo bloco conta para quests de mineração.
- Se o processo do servidor for morto à força, os últimos instantes podem se perder. Desligar sempre com `stop`.
- Com um só atacante, o coração de nível 1 leva cerca de 5 minutos para cair (100 golpes, um a cada 3 s).

## Ainda não feito
Torre de vigia, boss mundial, masmorras, relíquias, recompensa por cabeça, mercador viajante, zonas corrompidas, títulos, projeto coletivo e rebirth. A maioria depende de decisões em `ideias-servidor.md`.
