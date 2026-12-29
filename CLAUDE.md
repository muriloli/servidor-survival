# Servidor survival de Minecraft

Servidor survival para amigos, com economia, classes, clãs e temporadas. Mercado, quests, níveis, classes, clãs, coração e temporada funcionam e estão testados. As masmorras estão no mod e faltam ser jogadas por gente.

## Leia primeiro
- `ideias-servidor.md`: pedidos definidos, propostas a validar, mods prontos e ideias futuras.
- `detalhes-sistemas.md`: números, tabelas e divisão de trabalho. São propostas, não decisões fechadas.
- `sistemas.md`: o que já funciona, comandos de administração, configuração, backup e limites conhecidos.
- `contrato-mensagens.md`: regras de rede e de banco. Ler antes de criar mensagem, tela ou tabela.
- `teste-mods.md`: mods testados juntos, versões e configurações.
- `masmorras.md`: plano das masmorras e como ficaram no mod. O protótipo em `prototipo-masmorras` é a origem dos tipos, biomas e modelos exportados.

## Decisões técnicas
- Minecraft 26.2 com Fabric, no servidor e no cliente. O Paper foi descartado.
- Um único mod próprio, com telas no cliente e regras no servidor.
- O cliente envia só a intenção. Preço, saldo, dono do item e XP são sempre validados no servidor.
- Os jogadores instalam um modpack.
- Nem todos têm conta original, então o login depende de um mod como o EasyAuth.
- Nível máximo, curva de XP, liberações e árvore de habilidades ficam em arquivos de configuração.
- XP é calculado e entregue em um único lugar.

## Ambiente
- Usar o Java 25 em `C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot`. O padrão do Windows é o Java 8, por causa de outros projetos: não mudar o `JAVA_HOME` nem o `PATH` do sistema.
- Para Gradle e servidor, definir `JAVA_HOME` só no comando ou no script do projeto.
- MCP `minecraft-modding` (9.1.0): ler o código real do jogo na 26.2 antes de usar nomes de classes e métodos.
- Plugin `fabric-skills` (0.1.0): guias de Fabric.

## Comandos
- `.\gradle.ps1 build`: compila, roda os testes e gera o jar em `build/libs`.
- `.\gradle.ps1 runClientGameTest`: abre um cliente real e testa os sistemas pelas telas.
- `.\scripts\preparar-servidor.ps1`: monta ou atualiza `servidor-local` com os mods do manifesto e o jar compilado.
- `.\scripts\gerar-modpack.ps1`: gera o modpack dos jogadores em `build/modpack`.
- `.\scripts\backup.ps1`: copia mundo, banco, logins e configurações para `backups`.
- `.\iniciar-servidor.ps1`: liga o servidor local com os mods prontos.

## Regras
- Resposta do banco que mexe em jogador ou mundo passa por `ServerTasks`, nunca por `server.execute`, que perde a tarefa ao desligar.
- `server.properties` de `servidor-local` contém um segredo gerado: versionar só o que está em `config-servidor`.
- Conferir nomes de classes e métodos na versão 26.2. Tutoriais antigos usam nomes diferentes.
- Não colocar no repositório o código do jogo, mundos, backups ou senhas.
- Não copiar código nem recursos de mods sem conferir a licença.

## Próximos passos
1. Jogar as masmorras e ajustar a dificuldade, os prêmios e a frequência dos portais.
2. Jogar com os amigos e ajustar os números nos arquivos de configuração.
3. Decidir se o coração pode ficar cercado de blocos dentro de um terreno protegido.
4. Testar o Twilight Forest com os outros mods. Ele precisa ser baixado à mão.
5. Escolher o próximo sistema entre as ideias de `ideias-servidor.md`.
