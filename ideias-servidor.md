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
- Local onde um jogador ou grupo entra para enfrentar hordas de monstros.
- Cada masmorra é uma dimensão própria, acessada por um portal (formato exato a definir).
- A raridade define a chance de aparição: comum, incomum, rara, épica, lendária e mítica.
- Cada raridade é mais difícil que a anterior.

- Portais anunciados: o servidor avisa quando surge uma masmorra das raridades mais altas, com a região aproximada.
- Acontecem em dias e horários específicos: ver Agenda de eventos.

### Agenda de eventos
- Masmorras e eventos têm dia e hora marcados.
- De vez em quando acontece um evento ao vivo inesperado, fora da agenda.
- A definir: dias e horários, como avisar os jogadores e se o evento inesperado é sorteado pelo servidor ou iniciado por um administrador.

### Reformulação das classes
- Refazer as classes por completo. Hoje são seis: guerreiro, mago, curandeiro, armas pesadas, arqueiro e ladino.
- Classe nova: atirador, que usa armas de fogo.
- A definir: lista final, o que muda em cada classe, quais armas de fogo e de onde vem a munição.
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
