# Sistemas do mod

O que já funciona no jogo e como administrar. Os números são as propostas de `detalhes-sistemas.md` e podem ser trocados sem mexer no código.

## Para os jogadores
- Tecla **R** abre as telas: Perfil, Status, Habilidades, Classe, Mercado, Quests e Clã.
- Nível e moedas aparecem sempre à direita da hotbar.
- Clã: `/cla criar <sigla> <nome>`, `convidar`, `aceitar`, `sair`, `expulsar`, `oficial`, `lider`, `depositar`, `sacar`, `desfazer confirmar`, `coracao colocar`, `coracao remover` e `coracao evoluir`.
- Teleporte de clã: `/cla tp <jogador>` leva até um colega depois de 5 segundos parado.
- Contratos: botão na aba Quests. O autor pede itens e paga, e outro jogador entrega.
- Terreno: `/oclaims claim` reivindica a área (chunk) onde você está e `/oclaims unclaim` libera. Membros do mesmo clã têm acesso ao terreno um do outro.
- Site: http://127.0.0.1:8100, com o nome e a senha do jogo. `/mapa` mostra no chat um link que entra sem senha.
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
- **Mapa**: mostra o terreno do jogador e dos colegas de clã, mais 8 chunks em volta (`surroundingChunks`). O resto nem é enviado ao navegador.
- **Vizinhos no mapa**: o terreno de outro jogador dentro dessa distância fica preto. Uma base sem terreno reivindicado aparece. Só o jogador e os colegas são marcados; um estranho não aparece, isso fica para a torre de vigia.
- **Árvore de habilidades**: ocupa a tela inteira. Arrastar move, a roda do mouse aproxima e um clique em uma habilidade acesa aprende. Apontar para uma distante acende o caminho e mostra os pontos e o nível que faltam.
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
| `teleport.json` | Espera, recarga e tempo de combate do teleporte de clã |
| `map.json` | Endereço, porta e tempos do site, e distância em volta do terreno (`surroundingChunks`, de 0 a 32) no mapa. Só vale depois de reiniciar |
| `season.json` | Dimensões e força dos monstros em cada semana |

O limite de quem joga solo é o `maxPlayerClaims` de `config/openpartiesandclaims-server.toml`. O bônus do coração é gravado pelo nosso mod no `bonusChunkClaims` de cada jogador, então um valor posto ali à mão é substituído. Um `clans.json` criado antes do `claimsPerLevel` não dá terreno extra até receber esse campo.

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

## Clérigo
- Com o livro sagrado no inventário há o botão **Árvore do Clérigo**; com ele equipado, a aba **Clérigo**.
- **Aura de cura**: agachado, cura meio coração seu e do clã a cada 3 s, num raio de 6 blocos.
- **Livro de Heiter** (livro + barra de ouro + pena, na bancada): tem árvore própria, que não aparece na árvore geral. Exige a classe Curandeiro. As magias se lançam com a varinha ou o cajado, nas teclas 2, 3 e 4, sem gastar runas.
- **Smite**: espada que cai onde o jogador olha, raio de 4 blocos. **Pulso sagrado**: 5 blocos, fere e empurra mais forte de perto, e cura aliados.
- No fim, só uma das duas: **Julgamento** (2 s de carga, espada presa nas mãos, atinge uma linha de 9 blocos e aplica Wither por 4 s) ou **Santuário** (até 5 s segurando, cura em 10 blocos, Resistência e Saturação por 40 s). Para trocar, refazer a árvore.
- Aliados são o próprio jogador, o clã, o time e os animais domados deles. Aldeões não sofrem dano. O chão rachado é só imagem.
- Num servidor já criado, copiar o `skills.json` novo para `servidor-local/config/servidorsurvival`.
- Falta testar as magias com outro jogador do clã.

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
Torre de vigia, boss mundial, masmorras, relíquias, recompensa por cabeça, mercador viajante, zonas corrompidas, títulos, projeto coletivo e rebirth. A maioria depende de decisões em `ideias-servidor.md`.
