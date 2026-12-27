# Contrato de mensagens entre cliente e servidor

O código fica em `src/main/java/dev/servidorsurvival/network`. Versão atual do contrato: 1 (`ModPayloads.PROTOCOL_VERSION`).

## Regras
1. O cliente envia só a intenção. Preço, saldo, dono e XP nunca vêm do cliente.
2. O jogador é sempre quem enviou a mensagem (`context.player()`), nunca um campo dela.
3. O servidor valida tudo de novo, mesmo o que a tela já conferiu.
4. O que o servidor envia serve só para exibir. O cliente não calcula o resultado.
5. Uma mensagem por finalidade e por direção. Todo pedido tem limite por jogador (`RequestLimiter`).
6. Texto e lista sempre com tamanho máximo no codec.
7. Mudou, criou ou removeu mensagem: aumentar `PROTOCOL_VERSION` e atualizar este arquivo.

## Mensagens
| Id | Direção | Fase | Campos | Uso |
|---|---|---|---|---|
| `hello` | Servidor para cliente | Antes de entrar | `protocolVersion` (int) | Pergunta a versão do contrato |
| `hello_reply` | Cliente para servidor | Antes de entrar | `protocolVersion` (int) | Responde. Versão diferente é barrada com aviso |
| `profile_request` | Cliente para servidor | No jogo | nenhum | Pede o próprio perfil. Até 5 por segundo, o excesso é ignorado |
| `profile` | Servidor para cliente | No jogo | `balance` (long) | Estado atual do perfil |

Quem não tem o mod é barrado antes de entrar, com o aviso para instalar o modpack.

## Para as telas
- `ClientProfile.request()` pede o perfil e `ClientProfile.latest()` devolve a última cópia, vazia até a resposta chegar.
- Pedir ao abrir a tela, não ao entrar no mundo: o EasyAuth descarta mensagens de mods enviadas antes do `/login`.

## Para criar uma mensagem
1. Criar o `record` com `TYPE` e `CODEC` em `network`.
2. Registrar em `ModPayloads.register()`.
3. Tratar no servidor pelo `ServerPlayNetworking` e no cliente pelo `ClientPlayNetworking`.
4. Incluir no `PayloadCodecTest`.

## Banco de dados
- SQLite, em `servidorsurvival.db` dentro da pasta do mundo. O backup precisa levar o mundo e o banco juntos, com o servidor desligado.
- Todo acesso passa por `Database.transaction(...)`: ou grava tudo, ou não grava nada. As transações rodam uma por vez, fora da thread do servidor.
- Dentro da transação, usar só o banco. Para mexer em jogador ou mundo depois, voltar à thread do servidor, como em `PlayerService.sendProfile`.
- Mudança de tabela: novo arquivo em `src/main/resources/migrations` e nova linha no fim da lista em `Migrations`. Nunca editar uma migração já usada.
- Dinheiro é número inteiro, e o banco recusa saldo negativo.
