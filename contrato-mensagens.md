# Contrato de mensagens entre cliente e servidor

O código fica em `src/main/java/dev/servidorsurvival/network`. Versão atual do contrato: 8 (`ModPayloads.PROTOCOL_VERSION`).

## Regras
1. O cliente envia só a intenção. Preço, saldo, dono e XP nunca vêm do cliente.
2. O jogador é sempre quem enviou a mensagem (`context.player()`), nunca um campo dela.
3. O servidor valida tudo de novo, mesmo o que a tela já conferiu.
4. O que o servidor envia serve só para exibir. O cliente não calcula o resultado.
5. Uma mensagem por finalidade e por direção. Todo pedido tem limite por jogador (`RequestLimiter`).
6. Texto e lista sempre com tamanho máximo no codec.
7. Mudou, criou ou removeu mensagem: aumentar `PROTOCOL_VERSION` e atualizar este arquivo.

## Mensagens
Antes de entrar, o servidor pergunta a versão do contrato (`HelloPayload`) e o cliente responde (`HelloReplyPayload`). Quem não tem o mod ou tem outra versão é barrado, com aviso para instalar o modpack.

### Cliente para servidor (`ClientPayloads`)
| Mensagem | Campos | Uso |
|---|---|---|
| `SimpleRequest` | `request` | Pedidos sem campos: perfil, quests, clã, buscar entregas, redistribuir habilidades, mapa, organizar a mochila e beber a poção da masmorra |
| `MarketSearch` | `items`, `onlyOwn`, `sort`, `page` | Página do mercado. O cliente traduz o nome digitado em ids |
| `MarketSell` | `slot`, `item`, `count`, `price` | Vender por moedas |
| `MarketOffer` | `slot`, `item`, `count`, `wantedItem`, `wantedCount` | Trocar por outro item |
| `MarketBuy`, `MarketCancel` | `listingId` | Comprar ou cancelar um anúncio |
| `BuyStatus` | `statusId` | Comprar um nível de status |
| `UnlockSkill` | `skillId` | Liberar uma habilidade |
| `ChooseClass` | `classId`, `weapon` | Escolher a classe. `weapon` é uma das armas de `startingWeapons` ou vazio nas classes sem essa escolha |
| `ForgeWeapon` | `slot`, `item`, `level`, `power` | Forjar a arma da barra para o nível seguinte com o poder escolhido |
| `ForgeMotion` | `slot`, `item`, `motion` | Trocar qual poder dá o movimento da aura |
| `FirearmTrigger` | `held` | O gatilho da arma na mão foi apertado ou solto. O servidor decide se atira ou recarrega |
| `DeliverQuest` | `questId`, `period` | Entregar os itens que a quest pede |
| `ContractSearch` | `onlyOwn`, `page` | Página de contratos |
| `ContractCreate` | `item`, `count`, `reward` | Publicar um contrato |
| `ContractFulfill`, `ContractCancel` | `contractId` | Entregar os itens ou cancelar |

Em `ForgeWeapon`, `level` é o nível que a tela mostrou: se a arma já mudou, o servidor recusa em vez de cobrar de novo.

O `price` de `MarketSell` é o valor que o vendedor pede. Na compra, o cliente manda só o número do anúncio.

### Servidor para cliente (`ServerPayloads`)
| Mensagem | Campos | Uso |
|---|---|---|
| `Config` | `json` | Configuração em vigor, para as telas mostrarem nomes e preços |
| `Season` | `week`, `started`, `warOpen` | Estado da temporada |
| `Profile` | `balance`, `level`, `seasonXp`, `totalXp`, `classId`, `statuses`, `skills` | Perfil do jogador |
| `Notice` | `success`, `message` | Resultado de um pedido |
| `MarketPage` | `entries`, `page`, `pageCount`, `mailboxCount` | Anúncios e quantidade de entregas |
| `Quests` | `entries` | Quests e progresso |
| `ClanInfo` | `clan`, `invites` | Clã do jogador e convites |
| `ContractPage` | `entries`, `page`, `pageCount` | Contratos abertos |
| `MapInfo` | `dimension`, `bed`, `heart`, `members`, `ownLand`, `clanLand` | O que é do jogador ou do clã na dimensão em que ele está. O terreno explorado não passa pelo servidor |
| `FirearmUse` | `shooterId`, `action`, `ticks` | Um jogador por perto atirou, começou a recarregar, girou os canos ou parou. O cliente faz a animação, o clarão no cano e o coice |

### Masmorras (`DungeonPayloads`)
| Mensagem | Direção | Uso |
|---|---|---|
| `Answer` | cliente para servidor | Resposta a uma `Question`: número dela e opção. Número negativo é pergunta de portal |
| `Enter`, `Leave` | servidor para cliente | Entrada com nome, nível, regras e cores; saída com o resumo |
| `Status` | servidor para cliente | Objetivo, medidor, texto do que está na mira e bolsa. Só vai quando muda |
| `Message`, `Found`, `Question` | servidor para cliente | Aviso no meio da tela, itens ganhos e pergunta com até quatro opções |
| `MapView` | servidor para cliente | Só as salas e os caminhos já vistos |
| `Zone`, `ZoneMove`, `ZoneGone` | servidor para cliente | Áreas de perigo. O dano é calculado no servidor |
| `Titan`, `Mood`, `Push` | servidor para cliente | Pose da criatura gigante, nevasca e empurrão no jogador |
| `Portals` | servidor para cliente | Portais por perto, para desenhar |

O cliente não informa onde está nem o que usou: o servidor confere a mira, a distância e a sala.

Todos os pedidos dividem o mesmo limite: 15 por segundo por jogador. O excesso é ignorado. Só o `FirearmTrigger` fica fora: perder o aviso de que o botão foi solto deixaria a gatling atirando sozinha.

## Para as telas
- `ClientState` guarda a última cópia de cada mensagem. Uma página do livro estende `BookScreen`, e um sistema que ocupa a tela inteira estende `WideScreen`. As duas já têm os avisos.
- Uma página do livro separa a arte do conteúdo: `paint` pinta o papel só quando os dados mudam, e `draw` escreve textos e itens a cada quadro.
- Pedir os dados ao abrir a tela, não ao entrar no mundo: o EasyAuth descarta mensagens de mods enviadas antes do `/login`.

## Para criar uma mensagem
1. Criar o `record` com `TYPE` e `CODEC` em `network`.
2. Registrar em `ModPayloads.register()`.
3. Tratar no servidor com `Requests.on` e `Requests.execute`, que já aplicam o limite e respondem as recusas. No cliente, em `ClientState`.
4. Incluir no `PayloadCodecTest`.

## Banco de dados
- SQLite, em `servidorsurvival.db` dentro da pasta do mundo. O backup precisa levar o mundo e o banco juntos, com o servidor desligado.
- Todo acesso passa por `Database.transaction(...)`: ou grava tudo, ou não grava nada. As transações rodam uma por vez, fora da thread do servidor.
- Dentro da transação, usar só o banco. Para mexer em jogador ou mundo depois, usar `Requests.execute` ou `ServerTasks.transaction`, que devolvem o resultado na thread do servidor e terminam antes de ele desligar.
- Mudança de tabela: novo arquivo em `src/main/resources/migrations` e nova linha no fim da lista em `Migrations`. Nunca editar uma migração já usada.
- Dinheiro é número inteiro, e o banco recusa saldo negativo.
