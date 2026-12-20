# Batalha do Portal

## Teste local

1. Use a mesma versão do jogo em duas instâncias, de preferência em dois dispositivos na mesma rede Wi-Fi. Permita UDP na rede privada para o jogo. O anúncio usa UDP 47777 e cada instância abre uma porta UDP dinâmica. Desative o isolamento de clientes no ponto de acesso para este teste.
2. No primeiro, abra **Portal → Batalha Multiplayer → Criar Sala**. Copie o código de seis caracteres.
3. No segundo, abra **Portal → Batalha Multiplayer**, digite o código e toque em **Entrar**. Confira a contagem, as duas cores e a indicação LAN. Também é possível abrir `orbital://battle/CODIGO` com o código real.
4. Inicie no host. Mova a segunda Oct com aceleração e compare a posição, o combustível, a horda e os inimigos nas duas telas. Encerre a partida no host e confira o aviso do cliente. Teste também **Portal → Batalha Offline**.

O teste `MultiplayerTest` usa dois sockets no mesmo processo. Para repetir: `.\gradlew.bat :tests:test --tests MultiplayerTest`. Os testes independentes do serviço usam `python -B -m unittest discover -s tools -p test_battle_gateway.py`.

## Serviços

Por padrão, o código é descoberto na LAN. Para testes em rede controlada, `python tools/battle_gateway.py --bind 127.0.0.1 --http 8787 --relay 8788` atende sinalização HTTP e relay UDP na máquina local. Para outra máquina, substitua o endereço de loopback pelo IPv4 da interface de teste. Omitir `--relay` desliga o encaminhamento. Configure os dois jogos em `core/src/orbital/game/multiplayer/MpConfig.java` ou, no desktop, antes de `-jar`:

```
-Dorbital.mp.signaling=http://127.0.0.1:8787 -Dorbital.mp.relayHost=127.0.0.1 -Dorbital.mp.relayPort=8788
```

O serviço de desenvolvimento mantém salas em memória e usa o IPv4 de origem para reconhecer o host. **Não o exponha diretamente à Internet.** Ele não autentica participantes nem cifra o tráfego. Pessoas atrás do mesmo NAT podem compartilhar o mesmo IPv4. Para operação pública, implemente autenticação de sessão e do relay, limites de tráfego e HTTPS com certificado válido. Um proxy precisa preservar o IP real de forma confiável; o exemplo lê diretamente o endereço da conexão.

- **Sinalização:** `PUT /rooms/{codigo}` com anúncio binário `MpPackets.encodeRosterAdvert`, `GET` para localizar e `DELETE` ao fechar. `POST /rooms/{codigo}/ports` recebe a porta reflexiva do cliente em dois bytes big-endian. O `GET` do host no mesmo caminho recebe registros IPv4 de quatro bytes + porta de dois bytes. Ofertas duram três segundos; consultas do host renovam a sala por 90 segundos. Use IPv4 para essa troca. A descoberta LAN independe do serviço.
- **STUN:** UDP de saída para `stun.l.google.com:19302`, `stun1.l.google.com:19302` ou `stun.cloudflare.com:3478`. É possível substituir `MpConfig.stunServers` por servidores próprios. NAT simétrico pode exigir relay.
- **Relay opcional:** permita UDP na porta configurada. O host registra o código com pacote `OMT1` tipo 6 e renova a cada keep-alive. O relay aprende o endereço dos clientes pelos pacotes dirigidos ao host e devolve os pacotes pelo ID de destino. O tráfego direto continua fora do relay.
- **Convites:** para Android App Links, configure `orbital.mp.linkBase=https://SEU-DOMINIO/battle/`, ajuste o host no `android/AndroidManifest.xml` e publique `/.well-known/assetlinks.json` com pacote e impressão SHA-256 do certificado de assinatura correto. `orbital.game` é um valor provisório. No Windows, `.\desktop\register-battle-link.ps1 -Executable 'C:\Jogos\Orbital.exe'` registra `orbital:` para o usuário atual. O executável deve repassar `--mp-link=...` ao launcher. O registro inicia um processo; não encaminha à janela já aberta.

## Capacidade e limites

Cada cliente envia comandos ao host. O host simula todas as naves, resolve tiros e colisões e distribui estados completos a 20 Hz; entradas alteradas saem a até 30 Hz. Para N clientes, a saída aproximada é `N × 20 × bytes por estado`, mais cabeçalhos e retransmissões. O próprio estado cresce com o número de jogadores e projéteis. CPU, upload, perda de pacotes e tempo de quadro determinam o limite prático. Não há um número de vagas configurado.

As interrupções breves preservam a sessão em memória (timeout de 12 s e tolerância adicional de 8 s). Reiniciar o processo gera outra identidade. Não há migração do host. O mapeamento de roteador pede uma hora; partidas maiores podem perder essa rota. A descoberta NAT-PMP/PCP tenta os finais `.1` e `.254`; roteadores com outros gateways dependem das demais rotas.
