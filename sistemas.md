# Sistemas do mod

O que já funciona no jogo e como administrar. Os números são as propostas de `detalhes-sistemas.md` e podem ser trocados sem mexer no código.

## Para os jogadores
- Tecla **G** abre as telas: Perfil, Status, Habilidades, Classe, Mercado, Quests e Clã.
- Nível e moedas aparecem à direita da hotbar.
- A hotbar, o nível e as moedas somem depois de 3 segundos sem uso. Voltam ao trocar de espaço, apertar o número de um espaço, mudar um item da hotbar, gastar o item da mão, conjurar magia ou mudar o saldo ou o nível. Vida, fome e XP ficam sempre na tela e descem para o lugar dela.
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

O tempo da hotbar é de cada jogador: `hotbarSeconds` em `config/servidorsurvival/client.json`, na pasta do jogo dele. Com `0`, ela nunca some. Vale ao abrir o jogo de novo.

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
