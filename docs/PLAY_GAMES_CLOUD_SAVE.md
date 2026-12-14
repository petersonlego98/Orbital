# Cloud save com Google Play Games (Android)

O Android usa o serviço **Saved Games / Snapshots** do Play Games Services v2
(`PlayGames.getSnapshotsClient()` — o mesmo SDK `play-services-games-v2` já usado para
conquistas e login). Nenhuma dependência nova é necessária.

## Habilitação

No **Google Play Console → Play Games Services → Configuração**, ative **Saved Games**
para o jogo e adicione as contas de teste. Sem isso, as chamadas falham e o jogo apenas
registra o erro no log — o jogo continua funcionando com saves locais.

## O que é sincronizado

- **Novidades.** O snapshot se chama `orbital-novidades` e carrega um único
  arquivo JSON: a configuração da sessão de Novidades (casco, módulos dorsais, torres,
  suportes, tinta, fase das ondas e time inimigo).
- O arquivo local de Novidades vive em `<diretório de dados>/novidades/session.json`, fora de
  `saveDirectory`, exatamente para não virar slot de campanha.
- O limite do snapshot é de 3 MB para os dados binários. O jogo pergunta o valor real ao
  SDK (`getMaxDataSize()`) e não envia nada acima do limite. O JSON de Novidades tem
  poucos kilobytes.

- **Campanha individual.** Cada setor permanente usa `orbital-sector-v1-<planeta>-<id>`.
  A cópia contém o arquivo MSAV e os dados de `SectorInfo`, incluindo o estoque e os valores
  de mineração. Setores de esquadrão e a expedição temporária de Gier ficam de fora.
- **Inventário global e desbloqueios.** As cópias `orbital-inventory-v1` e `orbital-unlocks-v1`
  são independentes. Os desbloqueios são reunidos por nome. O inventário escolhido substitui
  o anterior para evitar duplicar recursos.
- **Amigos.** A lista usa `orbital-friends`. Ver `AMIGOS_HUD.md`.

## Sincronização da campanha

Ao entrar na conta e voltar ao menu, o jogo consulta a lista de cópias do Play Games.
Ao retomar o aplicativo, a consulta completa tem intervalo mínimo de um minuto.
O salvamento e a pausa também acionam uma verificação de mudanças locais. A pausa usa
o último arquivo gravado. Apenas o menu fora de partidas online permite restaurações.
O jogo confere a conta do Play Games e pausa a sincronização se a campanha local
estiver vinculada a outro jogador.

Cada cópia contém uma versão, um identificador e um resumo SHA-256 dos dados. O jogo
compara os dois lados com o último resumo sincronizado. Se ambos mudaram, escolha a
versão do setor ou do inventário que deseja manter. A outra fica em
`<diretório de dados>/campaign-backups/<identificador>/<resumo>/snapshot.bin`.
Para setores, também existe um arquivo `sector.msav` nessa pasta. As datas ajudam na
escolha, mas não determinam a versão vencedora.

Excluir um setor no aparelho preserva a cópia online. O jogo pede confirmação antes
de restaurar uma exclusão conhecida. Escolher manter apagado adia a oferta daquela
versão até uma nova sessão. Uma instalação sem histórico pode restaurar automaticamente.
Dados incompatíveis ou maiores que o limite do SDK ficam pendentes. Consulte o registro
`[GPGS-Campaign]` para identificar falhas. Cada cópia é independente, sem uma transação
única entre setores e inventário.

## Quando sincroniza Novidades

- **Sincronização (nos dois sentidos):** uma vez por processo, na primeira autenticação
  bem-sucedida no Play Games — silenciosa ou interativa. Vence o mais recente: se o
  snapshot da nuvem for mais novo que o arquivo local, ele é gravado por cima do arquivo
  local; se o arquivo local for mais novo, ele é enviado para a nuvem. Um jogador que
  entra com o login depois de mexer no modo Novidades continua sincronizado.
- **Upload:** também acontece quando a sessão de Novidades é salva, isto é, quando o
  jogador sai do modo para o menu e quando as ondas começam. O upload tem intervalo
  mínimo de 2 s, mas uma alteração nunca é descartada: se chegar algo durante o
  intervalo, uma nova tentativa é agendada.
- **Conflitos** no snapshot são resolvidos pela versão modificada mais recentemente
  (`RESOLUTION_POLICY_MOST_RECENTLY_MODIFIED`, com fallback manual limitado a 5 tentativas).

## Sobreviver a atualizações

O save de campanha e o save de Novidades são protegidos de formas diferentes:

| | Save de campanha (`.msav`) | Novidades (`session.json`) |
|---|---|---|
| Formato versionado | sim, 13 versões com leitores próprios | sim, marcador `version` no JSON |
| Conteúdo por nome | sim (blocos e entidades são gravados pelo nome) | sim (casco, blocos e slots pelo nome) |
| Tabela de renomeação | sim (`SaveFileReader.fallback`) | não se aplica: o nome é o identificador |
| Backup automático | sim (`*-backup.msav`, usado quando a carga falha) | sim (`session.json.bak`) |
| Erro amigável na tela | sim (`@save.corrupted`) | sim (a sessão nova assume) |

O arquivo de Novidades segue estas regras:

- **Formato antigo é migrado, não descartado.** O JSON carrega `version` (e o `build` que o
  escreveu, para diagnóstico). Uma configuração de uma versão anterior passa por
  `NovidadesSave.migrate()`, que atualiza os campos e regrava o arquivo, para que a próxima versão
  já leia o formato novo direto.
- **Formato novo é recusado, nunca aplicado.** Uma configuração escrita por uma build
  posterior é incompatível com esta: ela é guardada em `session.json.rejected` e o arquivo
  local é mantido. O mesmo vale para a nuvem — um aparelho com build antiga não recebe nem
  envia esse formato, para não quebrar o outro aparelho.
- **Backup de uma geração.** Cada gravação guarda a configuração anterior em
  `session.json.bak`. Se o arquivo principal ficar truncado (o aparelho morreu no meio da
  escrita), a leitura cai no backup.
- **Conteúdo que sumiu não derruba o resto.** Se um bloco foi removido do jogo, só aquele
  campo é ignorado; casco, ondas, tinta e os demais módulos continuam valendo.
- **Sessão sem casco não é gravada.** Uma configuração sem casco não poderia ser restaurada,
  então ela não substitui a última configuração boa.

Para o save de campanha, o ponto de atenção é o mesmo: ao mexer no conteúdo do jogo, quem
renomeia ou remove um bloco precisa atualizar a tabela de `SaveFileReader.fallback` e, se o
formato mudar, criar a próxima `SaveVersion`. É a tabela que faz um bloco renomeado continuar
sendo lido pelo nome antigo.

## Conflitos de Novidades

- **A sessão ativa manda.** Se uma restauração chega enquanto o jogador está dentro do
  modo Novidades, o arquivo local é sobrescrito, mas a sessão em memória não é remontada
  sob os pés dele. Ao sair do modo, a configuração da sessão é salva de novo e chega à
  nuvem.
- **O conteúdo é validado antes de sobrescrever.** Só um JSON válido substitui o arquivo
  local: uma resposta quebrada do Google não destrói uma configuração boa.

## Segurança

- As cópias ficam na conta do Play Games. A sincronização por Cloudflare e Supabase
  permanece desativada por padrão.

## Arquivos envolvidos

| Arquivo | Função |
|---|---|
| `core/src/orbital/game/cloud/` | Formato, validação, inventário, desbloqueios, setores e backups. |
| `android/src/orbital/android/PlayGamesCampaignSave.java` | Fila da conta e descoberta dos setores. |
| `android/src/orbital/android/CampaignSync.java` | Reconciliação de cada cópia com o Play Games. |
| `android/src/orbital/android/CampaignChoice.java` | Escolha entre versões e confirmação de restauração. |
| `core/src/orbital/game/NovidadesSave.java` | Formato da configuração: grava, lê, valida e reaplica a sessão. |
| `android/src/orbital/android/PlayGamesCloudSave.java` | Snapshot: upload, download, limite de tamanho, resolução de conflitos. |
| `android/src/orbital/android/PlayGamesService.java` | Cria o cliente após o login e dispara a sincronização. |
| `android/src/orbital/android/AndroidLauncher.java` | Escuta `NovidadesSavedEvent` e dispara o upload. |
| `core/assets/bundles/bundle*.properties` | Mensagem `novidades.session.restored`. |
