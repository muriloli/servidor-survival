# Servidor survival: ideias e decisões

O que já foi feito está em `sistemas.md`.

## Pedidos definidos
- Versão do Minecraft: 26.2, a mesma no servidor, no mod e no modpack.
- Servidor Fabric (substitui o Paper), com mods prontos, um mod próprio e Simple Voice Chat.
- Nem todos os jogadores têm conta original.
- Jogar solo ou em clã, sem obrigação.
- Loja com interface própria, sem baú. O jogador vende o que quiser por dinheiro ou por troca de itens.
- Dinheiro melhora os status pessoais.
- Quests.
- Clã com coração a proteger. Se for destruído, o clã é desfeito.
- Mundo mais difícil a cada semana e dimensões liberadas aos poucos (sem The End na semana 1).
- Mapa no navegador para acompanhar a própria base e ver jogadores por perto.
- Classes: guerreiro, mago, curandeiro, armas pesadas e outras, com efeitos visuais.
- Dimensões novas: Warden e Twilight.
- Nível máximo 70, com pontos para distribuir em uma árvore de habilidades.
- XP difícil e demorado, vindo de quests, não de matar mobs.
- Em clã, parte do XP da quest é dividida entre os membros.
- Hospedagem com acesso total ao servidor.
- Projeto feito em dupla: as partes mais difíceis ficam comigo.

## Propostas a validar
- Um único mod Fabric, com telas no cliente e regras sempre no servidor.
- VPS Linux em São Paulo, só depois dos testes locais.
- Temporadas de 6 semanas.
- Coração só atacável em horário de guerra.
- 1 ponto de habilidade por nível, 69 no total.
- Custo do nível N para o próximo: 100 + 10 x N.
- Divisão de XP: 80% para quem fez a quest e 20% entre os outros membros ativos nas últimas 24h.

- Boss mundial: o primeiro clã a chegar ativa o boss e tem cerca de 10 minutos para matá-lo. Se falhar, a vez passa para o próximo. Definir se solos participam.
- Relíquias: proibido guardar em baú. Voltam ao mundo após 48h com o portador offline. Deslogar em combate conta como morte.
- Teleporte de clã: 5 segundos parado e tempo de recarga. Bloqueado em combate, em guerra, perto do boss e com relíquia.
- Contratos: começar só com entrega de itens, conferida pelo servidor, com prazo e devolução do dinheiro se ninguém cumprir.
- Projeto coletivo: a dimensão abre quando a meta for cumprida e a semana mínima chegar. Definir o que acontece se a meta atrasar.
- Zonas corrompidas: procurar um mod para Fabric 26.2. Modificar ou reaproveitar código, texturas e modelos só se a licença permitir.
- Dimensão do Warden: escura e silenciosa, com inimigos que reagem ao som. Estudar se o Warden pode ouvir o chat de voz.

## Mods prontos para avaliar (declaram suporte ao Fabric 26.2, falta testar juntos)
- Twilight: The Twilight Forest, só da página oficial: https://www.curseforge.com/minecraft/mc-mods/the-twilight-forest
- Classes: Wizards, Paladins & Priests, Rogues & Warriors, Archers
- Combate: Better Combat
- Voz: Simple Voice Chat
- Login: EasyAuth
- Permissões: LuckPerms
- Terrenos: Open Parties and Claims (beta)
- Mapa: BlueMap
- Dimensão do Warden: criar no mod próprio. O Deeper and Darker não tem versão para a 26.2.

## Documentação
- Mod (telas e regras do jogo): https://docs.fabricmc.net
- Fim da ofuscação do código do Java: https://www.minecraft.net/article/removing-obfuscation-in-java-edition
- Tutoriais anteriores à 26.1 podem usar nomes de código diferentes.
- Não colocar o código do jogo no repositório.

## Para aprofundar depois

### Masmorras
Feitas no mod, com plano e protótipo em `masmorras.md`. Falta jogar para validar.

- Local onde um jogador ou grupo entra para enfrentar hordas de monstros.
- Todas ficam em uma dimensão só, cada partida no seu espaço, com entrada por portal.
- A raridade define a chance de aparição: comum, incomum, rara, épica, lendária e mítica.
- Cada raridade é mais difícil que a anterior.

- Portais anunciados: o servidor avisa quando surge uma masmorra das raridades mais altas, com a região aproximada.
- Acontecem em dias e horários específicos: ver Agenda de eventos.

### Agenda de eventos
- Masmorras e eventos têm dia e hora marcados.
- De vez em quando acontece um evento ao vivo inesperado, fora da agenda.
- A definir: dias e horários, como avisar os jogadores e se o evento inesperado é sorteado pelo servidor ou iniciado por um administrador.

### Reformulação das classes
- Refazer as classes por completo. Hoje são sete: guerreiro, mago, curandeiro, armas pesadas, arqueiro, ladino e atirador.
- O atirador já existe: ver Armas de fogo em `sistemas.md`.
- A definir: lista final e o que muda em cada classe.
- Mexe também na árvore de habilidades, nos itens iniciais e nos grupos de armas da Forja.

### Hordas contra a base
- Hordas de monstros podem atacar a base dos jogadores.
- A definir: quando acontecem, se atacam com o dono desligado, se quebram blocos ou o coração do clã e a recompensa por defender.

### Dragões
- Entram como boss, não como criatura que se encontra solta pelo mapa.
- Não podem ser domados nem usados pelo jogador.
- A definir: onde e quando aparecem, quantos tipos, a recompensa e se um deles vira o boss mundial.

### Títulos e conquistas
- Conquistas que dão títulos ao jogador.

### Recompensa por cabeça (gostei, ainda vou pensar melhor)
- Um jogador paga uma recompensa, e quem derrotar o alvo recebe.

### Lobby
- O jogador novo nasce em um lobby, e não direto no mundo.
- É uma dimensão separada.
- `/lobby` leva o jogador para lá quando ele quiser. `/sair` devolve para onde ele estava.
- Tem placares grandes com os rankings, para todos acompanharem.
- Visual aprovado como base em 29/12/2026: pátio no topo da montanha, muralha com três placares, pódio, livro no pedestal e portão. Exemplo em 3D: `prototipos/lobby/index.html`. Para usar as texturas do jogo e gerar o arquivo único `local/lobby.html`, rodar `extrair.py` e depois `juntar.py`, na mesma pasta.
- A definir: bloqueios do `/lobby` (combate, guerra, relíquia) e quais rankings aparecem.

### Chegada ao mundo
- Ao sair do lobby pela primeira vez, cada jogador cai em um lugar sorteado dentro de um raio de 2000 blocos.
- Amigos também caem separados, mesmo saindo do lobby juntos.
- O lugar sorteado tem sempre uma vila a até uns 600 blocos. Uma seta no livro aponta para ela.
- Proteção de novato: os monstros ignoram o jogador até ele terminar a missão 1, por no máximo 10 minutos.
- Quem morre sem cama volta ao ponto onde caiu.

### Abas do livro
Ordem decidida em 29/12/2026. A aba fechada não aparece no livro, e a trava também vale no servidor.

| Aba | O que abre |
|---|---|
| Quests (só a história) e Vídeo | Abertas desde o início |
| Perfil | Missão 1: pegar 32 troncos |
| Mapa | Marcar o renascimento em uma cama |
| Árvore | Missão 2: vencer 10 monstros |
| Quests diárias e semanais | Missão 3: falar com o NPC de uma vila |
| Status | Missão 4: entregar 16 ferros |
| Mercado | Missão 5: entregar 32 pães |
| Classe | Nível 10 |
| Forja | Primeiro núcleo, já no nível 10 |
| Clã | Convite de um clã ou nível 25 |

### NPC de quests nas vilas
- Para pegar as quests diárias e semanais, o jogador procura uma vila e conversa com um NPC próprio, que pode ser um aldeão específico ou um personagem nosso.
- As quests da história ficam no livro desde o início. As diárias e semanais só aparecem nele depois da primeira conversa com o NPC.
- Toda vila tem um NPC desses.
- Depois de pegar as quests, o jogador acompanha o progresso pelo livro.
- Para entregar, precisa voltar ao NPC.
- Muda o que existe hoje: as quests chegam sozinhas, os itens são entregues pelo livro e a recompensa sai na hora em que o objetivo é cumprido.
- A definir: aldeão ou personagem nosso, se a entrega vale em qualquer vila ou só na de origem, onde ficam as quests de clã, e o que acontece se a vila for destruída.

### Contratos entre jogadores
- Um jogador cria uma quest e paga quem a cumprir.
- O dinheiro é exigido e retido antes de a quest ser publicada.

### Projeto coletivo
- O servidor inteiro contribui para liberar cada dimensão.
- Ordem pensada: Nether, Warden, Twilight e The End (pode mudar). Alternativa sugerida: Twilight antes do Warden.

### Mercador viajante
- Aparece em um lugar aleatório, por pouco tempo, com itens únicos.

### Zonas corrompidas
- Áreas perigosas que crescem com o tempo.
- Avaliar um mod existente com algo parecido para adaptar.

### Boss mundial
- Evento por tempo limitado em algum lugar do mapa.
- Só o primeiro clã que chegar a tempo pode matá-lo.

### Teleporte de clã
- Teleporte entre membros do mesmo clã.

### Relíquias únicas
- Só existe uma de cada no servidor.
- Dá um benefício a quem a carrega.
- O portador fica destacado, por exemplo com uma aura em volta.
- Ao morrer, o portador sempre dropa a relíquia.

### Outros
- Rebirth.
