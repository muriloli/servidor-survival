# Detalhes dos sistemas

Propostas discutidas na fase de ideias. Os pedidos já definidos estão em `ideias-servidor.md`. O que já funciona, com estes números como padrão, está em `sistemas.md`.

## Níveis e XP
- Máximo 70, 1 ponto de habilidade por nível, 69 no total.
- Só quest dá XP. Matar, minerar e coletar podem ser objetivos de quest.
- XP próprio, separado do XP verde do Minecraft.
- Morrer não tira nível.
- Custo do nível N para o próximo: 100 + 10 x N, cerca de 31 mil XP até o 70.
- Guardar nível, XP da temporada e XP total separados, para permitir o rebirth depois.

| Quest | XP | Quantidade |
|---|---:|---|
| Diária | 100 | 3 por dia, acumula até 3 dias |
| Semanal | 500 | 3 por semana |
| Clã ou grupo | 1.000 | 1 por semana |
| História da temporada | 5.000 no total | Uma vez |

| Nível | Libera |
|---|---|
| 2 | Primeiro ponto da árvore |
| 5 | Vender no mercado |
| 10 | Classe e o ramo dela |
| 20 | Status intermediários |
| 25 | Criar um clã |
| 40 | Habilidades avançadas |
| 55 | Status máximos |
| 60 | Habilidade suprema |
| 70 | Título e visual exclusivos |

## XP em clã
- 80% para quem fez a quest e 20% divididos entre os outros membros.
- Só recebe quem completou uma quest nas últimas 24h. Sem ninguém elegível, quem fez fica com 100%.
- Quem entra no clã espera 48h para participar.
- XP recebido não é dividido de novo.
- Quests de grupo, para 2 a 4 jogadores, dão +10% de XP para cada um.

## Status e árvore
- Status: comprados com dinheiro, dão números (vida, força, velocidade, mineração, sorte), com custo crescente e limite, por exemplo +20%.
- Árvore: comprada com pontos, dá habilidades e efeitos.
- Ramos gerais: Combate, Sobrevivência, Coleta e Comércio, mais o ramo da classe.
- Cerca de 120 pontos possíveis para 69 disponíveis. Redistribuir custa dinheiro.

## Mercado
- Venda por dinheiro ou troca por itens, com busca, taxa de 5% e prazo.
- Evitar venda ilimitada ao servidor, porque farms automáticas quebram a economia.
- Tratar compra simultânea, inventário cheio e queda no meio da compra.

## Clãs
- O coração define o território e sobe de nível com dinheiro.
- Se cair, o clã acaba e o atacante leva parte do cofre. Os itens pessoais ficam com os donos.
- Jogador solo tem terreno menor e sem coração: 25 áreas, contra 40 a 100 por membro de clã, conforme o nível do coração.

## Mapa no navegador
- Com login, mostrando só o próprio território, o do clã e os chunks em volta. Feito: ver `sistemas.md`.
- Alerta de invasor por torre de vigia, comprada e melhorada, com alcance limitado.

## Temporada de 6 semanas
Rascunho anterior às dimensões Warden e Twilight. Precisa ser refeito para incluí-las.

| Semana | Libera | Dificuldade |
|---|---|---|
| 1 | Overworld, mercado e quests | Normal |
| 2 | Nether e clãs | Mobs mais fortes |
| 3 | Guerras de coração | Lua de sangue semanal |
| 4 | Boss do Nether | Mobs com habilidades |
| 5 | The End, em evento conjunto | Invasões às bases |
| 6 | Batalha final e premiação | Caos total |

## Divisão de trabalho
| Murilo (partes mais difíceis) | Amigo |
|---|---|
| Base do mod e banco de dados | Telas da loja, status, clã e quests |
| Economia e mercado | Quests e recompensas |
| Clãs, coração, território e guerra | Dificuldade semanal e bloqueio de dimensões |
| Níveis, classes, habilidades e status | HUD e efeitos visuais e sonoros |
| Comunicação entre cliente e servidor | Site no navegador |
| API em tempo real e login do site | Modpack e resource pack |
| VPS, deploy, segurança e backup | Eventos, preços e balanceamento |

Trabalho em repositório privado no GitHub, com branches e revisão por pull request.

## Hospedagem
- Desenvolver no PC primeiro. Contratar a VPS quando houver algo para testar com os amigos.
- VPS Linux em São Paulo, com bom desempenho por núcleo, NVMe e proteção DDoS que cubra UDP.
- Medir a memória no teste local antes de escolher o plano, porque os mods usam mais que um servidor simples.
- Docker, acesso por chave SSH e backup diário fora da VPS.
