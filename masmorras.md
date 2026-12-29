# Masmorras: plano e protótipo

Os números daqui são propostas. O protótipo serviu para decidir a forma. O mod foi escrito em 29/12/2026 e falta jogar para validar: comandos e regras em `sistemas.md`, diferenças em "Como ficou no mod".

## Como abrir
Abrir `prototipo-masmorras/index.html` com dois cliques. Não precisa de servidor nem de internet.

- **Planta:** arrastar gira, a roda aproxima, o botão direito move, a barra lateral corta os andares.
- **Jogar:** primeira pessoa. Os controles aparecem na entrada e na pausa.
- **Assistir:** um jogador automático percorre a masmorra.
- **Ajustes:** raridade, nível, jogadores, semana, semente e invencível. A semente fica no endereço: copiar o link leva à mesma masmorra.

Para ver todas de uma vez, abrir `prototipo-masmorras/masmorras.html`: as 47, com foto da arena, o desafio final e como vencer. É um arquivo só, dá para mandar para os amigos. Depois de mudar uma masmorra, refazer com `node prototipo-masmorras/ferramentas/catalogo/gerar.cjs`; os textos dos desafios ficam em `finais.json`, na mesma pasta.

As texturas e os modelos do jogo ficam em `prototipo-masmorras/local/`, fora do repositório. Em outra máquina, rodar `python prototipo-masmorras/ferramentas/extrair.py`. Sem isso o protótipo abre com desenhos próprios, mais simples. Para o dragão do Ice and Fire, rodar em seguida `python prototipo-masmorras/ferramentas/extrair-dragao.py caminho/do/iceandfire.jar`.

## O que os jogos grandes fazem e onde está no protótipo

| Recurso | Quem usa | Como ficou |
|---|---|---|
| Chaves, portas e atalhos | Zelda | Quatro chaves por cor e material. O gerador só aceita a planta depois de provar que ela tem solução. |
| Selos em qualquer ordem antes do fim | Zelda: Tears of the Kingdom | Da raridade incomum em diante, a porta final pede de 2 a 4 selos. |
| Uma mecânica própria por masmorra | Zelda | 47 mecânicas, uma por tipo. A última sala usa a mesma mecânica que as outras ensinaram. |
| Recompensa visível na porta | Hades | O prêmio da sala aparece na entrada, então dá para escolher o caminho. |
| Bênçãos que duram uma visita | Hades, Sekhemas | 14 bênçãos; aparecem três e escolhe-se uma. |
| Regras extras por dificuldade | WoW, Diablo IV | 16 regras, de nenhuma na comum a cinco na mítica. A regra e o pacto que mexem no chefe só saem onde há chefe. |
| Pactos: mais risco, mais prêmio | Path of Exile 2 | Altar com dois pactos e a opção de recusar. |
| Seguir ou sair com o prêmio | Trial of Chaos | Depois da última sala dá para descer mais um andar. Quem cai lá perde os itens. |
| Fenda, ritual, elites, mímico | Path of Exile 2 | Salas próprias e oito traços de elite. |
| Medalha por tempo, sem expulsar | WoW Mythic+ | Ouro, prata e bronze dão baús extras. Cair custa 15 segundos. |
| Piedade no sorteio | Genshin | Cada baú sem item épico aumenta a chance do próximo. |
| Alternar tensão e descanso | Left 4 Dead | O gerador intercala lutas, enigmas, fonte e mercador, e reduz a pressão de quem está apanhando. |
| Sala secreta e parede rachada | Zelda | De uma a três por masmorra; a parede quebra com golpes. |

## Como uma masmorra é gerada
1. **Forma.** Cada tipo desenha o próprio mapa. São 32 formas nas masmorras comuns, incomuns e raras: espiral, floco, torre, navio, labirinto, colmeia, relógio e outras.
2. **Missão.** O gerador distribui chaves, selos, atalhos e salas secretas e simula alguém resolvendo tudo. Sem solução, começa de novo.
3. **Blocos.** Salas, corredores, relevo, decoração e luz, com a paleta do bioma.
4. **Prova.** Um teste anda por cada sala e confere se dá para chegar a tudo.

A mesma semente dá sempre a mesma masmorra.

## Raridade
Só há chefe da épica para cima, por decisão de 29/12/2026.

| Raridade | Masmorras | Chance | Nível | Tamanho | Ondas | No fim | Regras | Porta final | Medalha até |
|---|---|---|---|---|---|---|---|---|---|
| Comum | as 40 | 46% | 1 a 15 | 8 a 9 salas | 2 | horda de 3 ondas | 0 | chave | 8 min |
| Incomum | as 40 | 27% | 10 a 25 | 10 a 12 salas | 2 | horda de 3 ondas | 1 | 2 selos | 11 min |
| Rara | as 40 | 15% | 20 a 40 | 13 a 15 salas | 3 | horda de 4 ondas | 2 | 2 selos | 15 min |
| Épica | 3 gigantes | 8% | 35 a 55 | 3 áreas, 16 construções | 3 | chefe de 3 fases | 3 | 3 selos | 26 a 27 min |
| Lendária | 2 gigantes | 3% | 50 a 65 | 5 áreas, 21 construções | 4 | chefe de 3 fases | 4 | 3 selos | 34 min |
| Mítica | 2 gigantes | 1% | 60 a 70 | 5 áreas, 26 construções | 4 | chefe de 4 fases | 5 | 4 selos | 44 min |

- O nível só muda os números: vida +4,5% e dano +2,5% por nível.
- A semana da temporada soma os mesmos percentuais já definidos para os mobs do mundo.
- Cada jogador a mais aumenta a quantidade de mobs em 45% e a vida do chefe em 75%. Os mobs comuns não ficam mais duros.
- Masmorra não dá XP direto. Ela serve de objetivo para quests, porque o XP vem só delas.

## Portais
Da comum à rara há um portal por raridade. Na épica são três, na lendária e na mítica são dois, e cada um leva a uma masmorra feita para ele. Abrir `prototipo-masmorras/portais.html` com dois cliques para girar em volta ou andar até eles.

| Raridade | Portal | Altura | O que acontece quando o jogador chega perto | Entrada | O que há atrás |
|---|---|---|---|---|---|
| Comum | A Cova | 31 blocos | As lanternas do cemitério acendem uma a uma, as janelas viram olhos e as portas se abrem | A porta do túmulo | Uma das 40 |
| Incomum | A Mandíbula | 37 | Os olhos acendem e o crânio abre a boca | A garganta | Uma das 40 |
| Rara | Os Carrascos | 46 | Os capuzes seguem o jogador e as espadas se descruzam | O arco entre os dois | Uma das 40 |
| Épica | A Garra | 55 | Dois dedos se erguem sobre a cabeça de quem entra e o chão se solta | O rasgo sob a palma | Terra Arrancada |
| Épica | A Faminta | 61 | Os galhos descem dos dois lados do caminho e a boca se abre | A boca no tronco | Mata Sem Fim |
| Épica | A Montanha | 62 | O que parecia um morro nevado levanta a cabeça, e as mãos de gelo largam a boca | A garganta, entre as duas mãos | Serra Adormecida |
| Lendária | O Olho | 73 | A pálpebra abre e a íris segue o jogador | A pupila, no alto da escada | Vale do Olho |
| Lendária | O Vigia de Ossos | 73 | As asas se abrem por cima do portão e a cabeça desce até quem chega | O portão do castelo | Cidade em Cinzas |
| Mítica | O Soberano | 112 | A cabeça se curva, a boca abre e as costelas se afastam | O peito | Dentro do Soberano |
| Mítica | O Afogador | 105 | Os braços se erguem em volta de quem chega | A boca, no meio dos braços | O Fundo |

- O portal dorme até alguém se aproximar. A distância em que acorda cresce com a raridade: de 38 a 92 blocos.
- Perto dele o céu fecha e a névoa toma a cor da raridade. No protótipo, da incomum em diante as nuvens giram em volta do portal. No mod, por enquanto, elas não giram.
- **No mod:** o portal inteiro é desenhado pelo nosso cliente, com as texturas dos blocos. Nada muda no terreno, então não há chão para devolver quando ele some, mas também não há parede: dá para atravessar a construção. A 26.2 já tem controles de névoa, céu, nuvens e cor da luz (`EnvironmentAttributes`), então o clima não exige shader.
- **Cuidado:** o Soberano ocupa cerca de 110 blocos de largura. O servidor precisa escolher terreno livre, longe de camas, terrenos e corações de clã.

## Masmorras gigantes
Só existem atrás dos portais épicos, lendários e míticos. A criatura do portal está lá dentro e age durante toda a exploração.

| Masmorra | Raridade | Como é | O que a criatura faz | Como usar a favor | Chefe |
|---|---|---|---|---|---|
| Terra Arrancada | Épica | Ilhas de terra e ruínas suspensas no vazio | A mão desce sobre a sombra no chão | Levar a horda para debaixo dela | O Dono da Mão |
| Mata Sem Fim | Épica | Floresta fechada, troncos do tamanho de torres | No escuro ela percebe o jogador e manda rangedores | Andar de lanterna em lanterna | O Coração da Mata |
| Serra Adormecida | Épica | Serra nevada com vila de caçadores, lago congelado e pedras de gelo, em volta da fera que dorme | Puxa o ar e sopra a serra inteira: quem estiver longe do fogo congela | Esperar ao lado de uma fogueira ou debaixo de um teto. A horda também congela e leva o dobro do dano | **Frostmaw** |
| Vale do Olho | Lendária | Vale de pedra negra e lava, com o olho no centro | O raio cai em quem estiver à vista | Ficar atrás de pedra ou muro até ele fechar | **Ferrous Wroughtnaut** |
| Cidade em Cinzas | Lendária | Cidade queimada, com praça, catedral e quartel | O dragão queima uma faixa inteira da rua | Entrar em uma casa e deixar a horda na faixa | **Dragão de Fogo** |
| Dentro do Soberano | Mítica | Costelas, pulmões, estômago, medula e coração | A cada batida do coração os mobs aceleram | Atacar logo depois, quando perdem o fôlego | O Guardião do Coração |
| O Fundo | Mítica | Fundo do mar sem água, com corais, naufrágio e cidade afundada | Um braço cai sobre uma faixa do chão | Golpear o braço preso: ele esmaga a horda | O Rei Afogado |

- **Tamanho:** de 341 x 341 a 497 x 345 blocos, com 47 a 74 mil blocos de chão para andar. As áreas são separadas por portões, e a chave de cada portão está em uma construção da área anterior.
- **Salas trancadas:** as construções fecham a porta quando a luta começa e só abrem no fim.
- **Exploração:** cada área tem dois baús escondidos longe da estrada e de 9 a 11 bandos dormindo no terreno, que acordam quando alguém chega perto.
- **Ao cair:** a pessoa volta à entrada da área ou ao último descanso, e quem a perseguia volta para o próprio lugar.
- **Congelado:** quem o sopro pega na Serra Adormecida fica preso por até 2,5 segundos e se solta mais cedo dando golpes. O chefe não congela.
- **Mapa:** mostra só as áreas já visitadas, com as estradas.

## Hordas
Cada sala tem um orçamento de pontos, e cada mob tem um preço. O tamanho da sala, a raridade, a distância da entrada e o número de jogadores definem o orçamento. Seis formações decidem como a horda chega, sem repetir a anterior: cerco, emboscada, falange, enxame, gotejo e comitiva.

São 22 tipos de sala. As de luta são horda, elite, minichefe, sobrevivência, geradores, defesa, fenda, ritual, colheita de almas, selo e a última. As outras são corredor da morte, três enigmas, tesouro, sala secreta, fonte, mercador, altar e entrada.

**Fim sem chefe.** Na comum, incomum e rara, a última sala é uma horda final: uma onda a mais que as outras salas, e a última onda vem com um elite no comando. Os baús, a medalha e a descida continuam iguais. Essas raridades também não têm minichefe; no lugar dele há uma sala de elite.

**O perigo do caminho volta na luta final.** Pedido de 29/12/2026, feito nas três que ainda não tinham isso:
- **Vale do Olho:** o Olho sobe no paredão da arena e muda de lado a cada vez que fecha. Sete pedras altas servem de abrigo, e de onde ele para dá para ver de metade a três quartos do chão.
- **Desfiladeiro das Agulhas:** um fosso dá a volta no meio da arena, coberto de tábuas soltas. Quando a pessoa pisa, a tábua e as vizinhas caem, e quem vem atrás vai junto. Mob comum que cai morre; elite perde 35% da vida e volta. As pontes do caminho agora são da mesma madeira, para a pessoa reconhecer o piso que cai.
- **Caçada Branca:** a nevasca entra pela porta e toma a sala aos poucos, até sobrar só o fundo. Cada uma das duas fogueiras a manda de volta para a porta. Ela fere também a horda, menos esqueleto errante, golem de neve e urso-polar. Agora dá para ver onde ela está, no caminho e na arena.

## Os 40 tipos
Aparecem nas raridades comum, incomum e rara. Todos os 65 biomas com terreno têm pelo menos uma masmorra. A Relojoaria Partida pode aparecer em qualquer dimensão.

| Masmorra | Bioma | Mecânica |
|---|---|---|
| Cripta do Rei Esquecido | planície, planície de girassóis | Os que se levantam |
| Coração do Carvalho-Mãe | floresta | Seiva elástica |
| Labirinto das Sebes Vivas | floresta florida | Sebes que andam |
| Colmeia Dourada | bidoal, bidoal antigo, prado | Mel e fumaça |
| Mansão do Ilusionista | floresta escura | Cópias |
| Jardim que Range | jardim pálido | Não desvie o olhar |
| Santuário das Cerejeiras | bosque de cerejeiras | Rajadas |
| Covil do Alfa | taiga, taiga de pinheiros antigos, taiga de abetos antigos | Líder da matilha |
| Caçada Branca | taiga nevada, bosque nevado | A nevasca persegue |
| Palácio do Floco Eterno | planície nevada, picos de gelo | Chão de gelo |
| Mosteiro do Pico | picos escarpados, picos congelados, encostas nevadas, picos rochosos | Frio cortante |
| Navio Preso no Gelo | oceano congelado, oceano congelado profundo, rio congelado, praia nevada | Porão alagando |
| Templo da Chuva | selva, selva esparsa | Piso traiçoeiro |
| Torre das Mil Lâminas | selva de bambu | Foco |
| Pirâmide Soterrada | deserto | Areia que enche |
| Mina do Ouro Perdido | terras áridas, terras áridas arborizadas | Carrinhos desgovernados |
| Desfiladeiro das Agulhas | terras áridas erodidas | Pontes que desabam |
| Coliseu da Savana | savana, planalto da savana | A plateia |
| Ossada do Titã | savana ventosa | Batimento |
| Palafitas da Bruxa | pântano | Caldeirões |
| Raízes Afogadas | manguezal | O nível da água |
| Fortaleza dos Saqueadores | colinas ventosas, colinas de cascalho, floresta ventosa | O alarme |
| Reino do Micélio | campos de cogumelos | Esporos |
| Monumento Afundado | oceano, oceano profundo, oceano frio, oceano frio profundo | Fôlego |
| Concha do Náutilo | oceano quente, oceano morno, oceano morno profundo | Correnteza |
| Comportas do Rio Velho | rio | Comportas |
| Farol Apagado | praia, costa rochosa | O feixe |
| Jardim Enterrado | cavernas exuberantes | Folhas que cedem |
| Garganta de Pedra | cavernas de espeleotemas | Dentes que caem |
| Caldeira de Enxofre | cavernas de enxofre | Gêiseres |
| Cidade do Silêncio | escuridão profunda | Ruído |
| Pontes em Brasa | vastidão do Nether | Bombardeio |
| Bastião Carmesim | floresta carmesim | Ganância |
| Floresta do Avesso | floresta distorcida | Mundo duplo |
| Ossuário das Almas | vale das almas | Almas soltas |
| Forja de Basalto | deltas de basalto | A lava sobe |
| Prisão dos Obeliscos | ilha do End | Cristais |
| Cidade Partida | terras altas do End, terras médias do End | Levitação |
| Ilhas do Vazio | terras estéreis do End, pequenas ilhas do End | Gravidade incerta |
| Relojoaria Partida | qualquer dimensão | Os ponteiros |

A ficha de cada tipo, no protótipo, explica a mecânica, o jeito de vencê-la, os mobs e a inspiração.

## Chefes já encaixados
Só no protótipo, desde 28/12/2026. Nada foi para o mod nem para o servidor.

| Chefe | Masmorra | Como luta | Quando bater | Modelo |
|---|---|---|---|---|
| Ferrous Wroughtnaut | Vale do Olho | Machadada em linha, giro que persegue, onda no chão e investida | A armadura segura 75% do dano pela frente: bater pelas costas ou com o machado preso no chão | Nosso, feito a partir da imagem |
| Frostmaw | Serra Adormecida | Sopro de gelo que deixa lento, salto, onda no chão e investida | Depois de cada salto | Nosso, feito a partir da imagem |
| Dragão de Fogo | Cidade em Cinzas | Queima as ruas durante a exploração e desce na arena: jato de fogo, voo com fogo, golpe de asas, investida e salto | Quando pousa cansado do voo | Ice and Fire (LGPL-3), com as animações do mod |

- Decisão de 29/12/2026: o Wroughtnaut fica no Vale do Olho, e o Frostmaw ganhou uma masmorra de neve feita para ele, a Serra Adormecida, com o portal A Montanha.
- A criatura do portal da neve é uma fera do mesmo tipo do Frostmaw, do tamanho de um morro. O Frostmaw da arena é o filhote dela: assim o do Mowzie's Mobs serve sem precisar aumentar.
- O Wroughtnaut e o Frostmaw do protótipo são só marcadores de lugar, e ficam assim. **No mod, as masmorras usam os chefes oficiais do Mowzie's Mobs**, com modelo, animações e golpes do próprio mod. Não criar chefes nossos.
- O portal da Cidade em Cinzas, O Vigia de Ossos, continua sendo o dragão de ossos antigo.

## Masmorras que ainda precisam de chefe
São 4 das 7 gigantes. Hoje usam um mob do jogo aumentado, e a ficha avisa. Os candidatos são sugestões e não foram testados nelas.

| Raridade | Masmorra | Candidato |
|---|---|---|
| Épica | Terra Arrancada | Golem de ouro da lista abaixo, ainda sem mod encontrado |
| Épica | Mata Sem Fim | Void Blossom |
| Mítica | Dentro do Soberano | Chaos Monarch |
| Mítica | O Fundo | Draugr |

## Chefes que queremos adicionar
Escolhidos pelo usuário por imagem, em 28/12/2026. Os nomes são provisórios e a masmorra de cada um é só sugestão.

| Chefe | Como é | De onde parece ser | Onde combinaria |
|---|---|---|---|
| Dragão de fogo | Dragão vermelho grande, que voa e cospe fogo | Ice and Fire, já testado em uma cópia do servidor | Encaixado na Cidade em Cinzas |
| Cavaleiro de ferro | Armadura cinza gigante, elmo com chifres, olhos vermelhos e machado de duas lâminas | Ferrous Wroughtnaut, do Mowzie's Mobs | Encaixado no Vale do Olho |
| Fera do gelo | Corpo enorme de pelo branco, mãos azuis, galhadas e símbolo azul brilhante na boca | Frostmaw, do Mowzie's Mobs | Encaixado na Serra Adormecida |
| Esqueleto de manto | Esqueleto com chifres, penacho e manto vermelhos, joia azul no peito e mãos enormes | Não identificado | Dentro do Soberano |
| Golem de ouro | Golem de pedra escura com rachaduras de ouro, correntes e símbolo vermelho nas costas | Não identificado | Terra Arrancada |

### Mowzie's Mobs com só os chefes ligados

Decisão de 28/12/2026: usar o mod pronto, com só os chefes escolhidos, e desligar o resto. Testado em 28/12/2026 num mundo local e numa cópia separada do servidor com dois jogadores, junto com os nossos mods e o Ice and Fire: funciona, com um conserto que já está no nosso mod. **Instalado em 28/12/2026** no `servidor-local`, no modpack e no perfil do Modrinth.

- **Versão:** o mod oficial vai só até a 1.21.1, sem Fabric. Existe uma adaptação não oficial para a 26.2 com Fabric, a [1.9.0 de roggy666](https://github.com/roggy666/MowziesMobs-26.2/releases/tag/26.2-Fabric), de setembro de 2026, com poucos downloads. O arquivo pronto tem as mesmas classes do código publicado e não acessa internet, arquivos nem outros programas.
- **Dependências:** GeckoLib 5.5.8 (novo para nós), Forge Config API Port e Fabric API (já usamos).
- **Licença:** "todos os direitos reservados", mas libera uso particular e modpack particular. Não colocar arquivos do mod no repositório nem em modpack público sem cumprir as regras de crédito.
- **Chefes disponíveis:** Ferrous Wroughtnaut (40 de vida, só leva dano pelas costas depois de errar o golpe), Frostmaw (250 de vida), Umvuthi, o pássaro do sol, e o Escultor (140 de vida). Os dois últimos são candidatos para outras masmorras.
- **Como desligar o resto**, em `config/mowziesmobs-common.toml`:
  - `spawn_rate = 0` em foliaath, umvuthana, naga, lantern, grottol, bluff e Elokosa;
  - `generation_distance = -1` em ferrous_wroughtnaut, umvuthi, frostmaw e sculptor;
  - `stealable_ice_crystal = false` no frostmaw.
- **Receitas, conquistas e itens que os chefes soltam:** saem por um pacote de dados, como no dragão. Os itens continuam no modo criativo.

| O que o mod põe sozinho | No padrão | Desligado |
|---|---|---|
| Tipos de criatura nos biomas | 6 | 0 |
| Construções, em 675 lugares olhados | 78 | 0 |
| Receitas | 12 | 0 |
| Conquistas | 29 | 0 |

- **Ferrous Wroughtnaut:** acorda quando o alvo chega a 4,5 blocos. Pela frente não levou dano; pelas costas, depois do golpe, levou 12. Parado na frente dele, com armadura de netherita, o jogador perdeu cerca de 230 de vida em 15 segundos: baixar o `attack_multiplier`.
- **Frostmaw:** acordou, rugiu e usou sopro de gelo, bola de gelo, patadas e pancada no chão. O jogador perdeu cerca de 100 de vida em 23 segundos.
- **Barra de vida própria**, vista no Wroughtnaut. Nenhum bloco da arena foi quebrado nas duas lutas.
- **Erro consertado no nosso mod:** quando o Frostmaw congela um jogador e há outra criatura ao alcance da espada, o Better Combat fecha o jogo dele. O conserto é o `FrozenSeatMixin`, só no cliente, e não faz nada sem o Mowzie's Mobs. Na mesma luta, o jogador sem o conserto caiu no primeiro congelamento com uma vaca ao lado; o que tinha o conserto passou por 16 congelamentos, 7 deles com vacas ao lado, sem cair.
- **Itens:** os do Mowzie's não caem mais. As armas e armaduras que ainda caíam vêm dos mods de RPG: `config/rpg_series/loot_equipment_v2.json` já cita os chefes do Mowzie's. Sem as cinco entradas `mowziesmobs:entities/...`, o Frostmaw não largou nada.
- **Na cópia do servidor**, com dois jogadores de netherita e espada de netherita:
  - Frostmaw: morreu em 34, 26 e 19 segundos. Fácil demais para dois, aumentar a vida.
  - Wroughtnaut: 32 dos 40 de vida em 58 segundos; tirou cerca de 13 por golpe, 375 no total, de quem ficou na frente. Um jogador comum cai em dois golpes.
  - Umvuthi chama ajudantes e o Escultor levanta blocos em volta. Os dois aparecem e reagem sem erro, mas a luta completa não foi avaliada.
  - Depois de desligar e ligar, o chefe continuou no lugar e tudo seguiu desligado.
  - Nenhuma criatura do Mowzie's nasceu à noite em selva, savana, floresta escura, neve e planície, e nenhuma construção foi achada.
- **Nomes em inglês:** o mod não tem tradução para o português.
- **Onde está:** configuração testada e vídeos em `build/chefes-mowzie`, fora do git.
- **Como foi instalado:** ao jar que cada lado já usava foi somado só o conserto, porque esta branch é mais antiga que eles. Ao juntar as branches, somar `FrozenSeatMixin` à lista de `servidorsurvival.client.mixins.json`; um jar gerado sem isso traz o erro de volta.
- **Para desfazer:** os jars e o modpack anteriores estão em `backups/antes-do-mowzie`, e o mundo e as configurações em `backups/servidor-2026-12-28-235503.zip`.
- **Servidor sem o Mowzie's:** quem tem o mod não entra, porque o jogo procura a música do disco dele. O pacote de dados `build/chefes-mowzie/aceita-o-mowzie`, na pasta `world/datapacks` desse servidor, resolve; testado.

O esqueleto e o golem seguem sem origem confirmada.

### Parecidos que dá para usar
Pesquisa de 28/12/2026. Nenhum foi testado no jogo ainda.

| Mod | Chefes | Na 26.2 com Fabric | Licença |
|---|---|---|---|
| [Soulslike Weaponry](https://github.com/mariumbacchus/Soulslike-Weaponry) | Returning Knight, Moonknight, Accursed Lord, Chaos Monarch, Draugr, Frost Giant, Day Stalker, Night Prowler | Não. Os modelos e as animações estão abertos; a luta teria de ser feita no nosso mod | CC0: uso livre |
| [Bosses of Mass Destruction](https://github.com/FeskaXD/bosses-of-mass-destruction-26.3-port) | Night Lich, Nether Gauntlet, Obsidilith, Void Blossom | Não. Há adaptação não oficial para a 26.3, que teria de voltar para a 26.2 | LGPL-3 |
| [The Graveyard](https://modrinth.com/mod/the-graveyard-fabric) | Corrupted Champion | Sim | GPL-3 |
| [Mutant Monsters](https://modrinth.com/mod/mutant-monsters) | Mutantes de zumbi, esqueleto, creeper e enderman; servem mais como minichefes | Sim | AGPL-3 |
| [Threateningly Mobs Continued](https://modrinth.com/mod/threateningly-mobs-continued) | Vários gigantes, com estilo mais longe do vanilla | Sim | MIT |
| [AdventureZ](https://modrinth.com/mod/adventurez) | Blackstone Golem | Não, só 1.21.1 e 26.3 | GPL-3 |

Ficam de fora, por não terem Fabric e por causa da licença: L_Ender's Cataclysm e Bosses'Rise.

Troca sugerida: Moonknight no lugar do cavaleiro de ferro, Chaos Monarch no lugar do esqueleto de manto e Frost Giant no lugar da fera do gelo.

## O que foi testado
- **Plantas:** 252 na última rodada, de todos os tipos nas raridades em que aparecem, sem falha. Antes disso, 1.440 dos 40 tipos.
- **Terras gigantes:** nenhum portão pode ser contornado, nenhum caminho obrigatório passa por lava e não há buraco de onde não se saia. A planta que não passa é refeita.
- **Até o fim:** em 29/12/2026, depois de tirar os chefes, um jogador automático invencível terminou as 40 em comum, incomum e rara, e as seis gigantes que existiam. No mesmo dia terminou também a Serra Adormecida e, de novo, o Vale do Olho com o Wroughtnaut. Isso prova que dá para chegar ao fim, não que a dificuldade está boa.
- **Sem invencibilidade:** ele terminou as 40 comuns, em 3:13 em média, e 34 das 40 raras, em 7:33. Com chefe eram 40, em 3:17, e 23, em 10:21. O limite do bronze na rara é 15 minutos, então as medalhas ficaram mais fáceis e podem precisar de ajuste.
- **Gigantes:** nenhuma das sete foi terminada por ele sozinho sem invencibilidade. Ele joga pior que uma pessoa, mas **da épica para cima a dificuldade ainda precisa de ajuste com gente jogando**.
- **Portais:** dá para chegar andando até as dez entradas, todos reagem ao jogador e a construção é sempre igual.
- **Lutas finais novas:** o jogador automático invencível terminou de novo as três. Sem invencibilidade, terminou o Desfiladeiro e a Caçada em comum e rara, mas caiu mais no Desfiladeiro raro: ele não sabe usar o fosso. Falta ver com gente jogando.
- **Queda no abismo:** quem caía no Desfiladeiro, na Garganta de Pedra, nas Comportas, na Caldeira de Enxofre e na Forja de Basalto ficava preso no fundo. Agora volta para o último chão firme, com a perda de vida de sempre.
- Vários jogadores só mudam os números no protótipo. Jogar junto de verdade fica para o mod.

Para repetir, dentro de `prototipo-masmorras`: `node testes/regras.cjs`, `node testes/portais.cjs`, `node testes/geracao.cjs 2`, `node testes/vastas.cjs 6 mata` e `node testes/partidas.cjs epica deus 1`.

## Como levar para o mod
1. **Dimensão e entrada.** Uma dimensão vazia, `servidorsurvival:masmorras`, com cada masmorra em um espaço separado e distante das outras. É o mesmo padrão de `WardenDepths`. Inclui portal, grupo, saída, queda da conexão e reinício do servidor.
2. **Gerador.** Passar a forma, a missão e a prova para Java, calculando fora da thread principal e colocando os blocos aos poucos, a cada tick. Repetir os testes de sementes no JUnit.
3. **Salas e hordas.** Orçamento, formações e portas, com três tipos completos: Cripta, Colmeia e Pirâmide.
4. **Prêmios.** Baú por jogador, bênçãos, mercador e medalha. Saldo e itens sempre no servidor.
5. **Mecânicas.** Levar os outros 37 tipos em grupos de quatro ou cinco. Nenhum deles tem chefe.
6. **Masmorras gigantes.** Uma de cada vez, começando pela Mata Sem Fim. No Vale do Olho e na Serra Adormecida, a arena chama o Ferrous Wroughtnaut e o Frostmaw oficiais do Mowzie's Mobs. Cada partida ocupa até cerca de 500 x 350 blocos: o terreno precisa ser colocado por área, antes de o portão abrir, e o espaço entre partidas tem de crescer. A criatura é desenhada pelo nosso cliente, com as mesmas peças do portal; dano e posição ficam no servidor.
7. **Raridade no mundo.** Sorteio dos portais, aviso da região nas raridades altas e semanas da temporada.

Tipos, raridades, regras e mobs ficam em JSON, como os outros sistemas. No mod, os mobs mantêm a inteligência do próprio jogo; a do protótipo é só uma aproximação.

Cuidados: o quebra-cabeça de estruturas do jogo alcança 128 blocos, pouco para as formas maiores, por isso o gerador é próprio. Os jogadores não podem quebrar nem colocar blocos lá dentro. O Twilight Forest só entra depois de testado com os outros mods.

## Como ficou no mod
Os sete passos acima estão feitos. O que foi decidido no caminho, para confirmar jogando:

- **Uma dimensão só**, com cada partida em uma faixa separada. Até 4 partidas ao mesmo tempo, sendo 1 gigante.
- **Queda:** volta à última fonte, com mais 15 segundos no relógio. No andar extra, a pessoa sai e perde os itens e as moedas que juntou, também os dos andares anteriores.
- **Portais:** um sorteio a cada 30 minutos, até 3 abertos, entre 90 e 220 blocos de um jogador. Fecham em 45 minutos. Cada um serve a um grupo, e quem chega depois entra na mesma partida.
- **Aviso:** quem está perto recebe a distância e a direção. Da épica para cima, todos recebem as coordenadas.
- **Prêmios:** itens do próprio jogo, por grau, em `dungeons.json`. Itens exclusivos continuam sem decisão.
- **Chefes:** o Ferrous Wroughtnaut e o Frostmaw são os do Mowzie's Mobs, com o corpo, os golpes e a barra de vida deles. O Wroughtnaut só sofre um golpe por vez que o machado prende no chão, e pelas costas, então tem bem menos vida que os outros chefes. Sem o mod instalado, entra um mob do jogo no lugar. O dragão da Cidade em Cinzas usa o nosso modelo até o Ice and Fire ser instalado.
- **Bênção "Esquiva longa":** o jogo não tem esquiva, então virou 15% de chance de escapar de um golpe.
- **Mobs:** mantêm a inteligência do próprio jogo.
- **Mapa:** a sala em luta fica carregada mesmo sem ninguém perto. Sem isso, um teleporte longo guardava o mob no disco e a sala o contava como morto.

Os arquivos `masmorras.json`, os biomas e os modelos saem do protótipo: `node ferramentas/exportar-mod.cjs` e `node ferramentas/exportar-modelos.cjs`, dentro de `prototipo-masmorras`. Mudou a forma lá, exportar de novo.

Para testar sozinho em um cliente real, definir a variável `MASMORRAS` (como `cripta:rara,vale`) ou `PORTAIS` (como `comum,epica` ou `todos`) antes de `.\gradle.ps1 runClientGameTest`.

## Fontes
- Zelda: [estrutura das masmorras](https://www.gamedeveloper.com/design/depicting-the-level-design-of-a-legend-of-zelda-dungeon) e [Templo do Vento](https://zeldawiki.wiki/wiki/Wind_Temple)
- WoW: [Mythic+](https://warcraft.wiki.gg/wiki/Mythic%2B) e [regras extras](https://warcraft.wiki.gg/wiki/Mythic%2B_affix)
- Path of Exile 2: [Trial of Chaos](https://maxroll.gg/poe2/resources/trial-of-chaos)
- Genshin: [Ley Line Disorder](https://genshin-impact.fandom.com/wiki/Ley_Line_Disorder)
- Geração: [Unexplored](https://www.boristhebrave.com/2021/04/10/dungeon-generation-in-unexplored/), [chaves e portas](https://www.boristhebrave.com/2021/02/27/lock-and-key-dungeons/) e [Dead Cells](https://deepnight.net/tutorial/the-level-design-of-dead-cells-a-hybrid-approach/)
