# Aceleração no Android

## Como ativar

As opções ficam em Gráficos avançados e começam desligadas. A seleção do renderizador da janela no desktop continua independente.

- Em ARM64, ative o processamento paralelo do Android e o movimento paralelo de unidades ou projéteis. A biblioteca NEON executa uma verificação inicial e entra em lotes elegíveis com pelo menos 256 linhas, respeitando o limite de calibração do sistema. A falta da biblioteca ou uma falha na verificação mantém o caminho Java. Unidades terrestres e aquáticas mantêm as colisões originais.
- Partículas 3D na GPU usa compute do OpenGL ES 3.1 e desenho por instâncias. O buffer de resultados alimenta diretamente os atributos dos vértices.
- Priorizar Vulkan Compute também ativa as partículas na GPU. O Vulkan processa o lote e o OpenGL ES 3.0 ou superior apresenta as instâncias. Se o dispositivo Vulkan falhar, o jogo tenta o compute do OpenGL ES 3.1. Sem ambos, o desenho padrão continua disponível. Esta opção é experimental porque a sincronização e a transferência entre APIs podem superar o ganho de cálculo.
- Reduzir partículas 3D com aquecimento consulta o estado térmico a partir da API 29 e a previsão do ADPF a partir da API 30. A leitura ocorre a cada 11 segundos durante a atualização dos efeitos. A admissão de novas partículas pode cair para 75%, 50% ou 25% do limite da cena. A recuperação sobe uma faixa após duas leituras mais frias. Partículas existentes terminam normalmente.

## Alcance

O caminho gráfico atende aos lotes de 64 a 8.192 partículas de Fx3D, incluindo batalha espacial, cometa e viagem. A GPU calcula tamanho, rotação, intensidade, cor pré-multiplicada e geometria dos sprites e rastros. A CPU mantém o ciclo de vida e a posição das partículas para permitir a troca de caminho entre quadros. As cenas continuam usando seus limites originais. O Vulkan atua na computação e a janela Android permanece em OpenGL ES.

## Verificação local

Execute a partir da raiz do projeto. A tarefa Gradle compila C para Android usando o NDK do projeto. O código C++ do desktop usa MSVC.

1. Execute `gradlew.bat :android:compileOrbitalAcceleration`. A saída padrão fica em `android/build/generated/acceleration/jni`.
2. Com Unicorn e pyelftools instalados, execute `python android/acceleration/tests/check_neon.py android/build/generated/acceleration/jni/arm64-v8a/liborbital_neon.so`. O teste emula as instruções ARM64 com dois serviços JNI simulados e compara todos os bytes com a referência, inclusive fora da fatia.
3. No Windows com ANGLE do emulador Android instalado no SDK padrão, execute `python android/acceleration/tests/check_gles.py`. O teste compila os programas e verifica o buffer de compute, incluindo uma linha sentinela.
4. Execute `python android/acceleration/tests/check_thermal.py` com o JDK disponível. O teste usa um relógio e um serviço de energia simulados. A classe ThermalBudgetTest também cobre as transições de nível.
5. ParticleSmoke usa um pbuffer EGL no emulador e verifica cores, limites do sprite, seleção de Vulkan, retorno ao caminho padrão no ES 3.0 e restauração do estado gráfico. O teste precisa da biblioteca Vulkan da ABI do emulador e dos três shaders originais. A Activity de teste é independente do APK do jogo.

## Verificação em jogo pendente

Comparar os mesmos efeitos com as opções desligadas, com OpenGL ES e com Vulkan. Observar transparência, rastros, retorno após pausa e troca de cena. Comparar tempo de quadro, consumo e estabilidade térmica sob carga prolongada. Conferir o movimento em ondas grandes com e sem processamento paralelo. A equivalência dos testes locais não estabelece ganho de FPS.

## Medição em jogo (2026-12-16)

Batalha de 8.000 unidades com cerca de 9.300 projéteis, pacote de teste depurável, 120 quadros por fase na ordem desligado, ligado, ligado, desligado. "Antes" e "depois" se referem à busca de alvo em `Units.closestEnemy`.

| Aparelho | Versão | Quadro, desligado | Quadro, ligado | Unidades, desligado |
|---|---|---|---|---|
| Moto G34 (ARM64) | antes | 437 ms | 467 ms | 226 ms |
| Moto G34 (ARM64) | depois | 415 ms | 430 ms | 187 ms |
| BlueStacks (x86_64) | antes | 107 ms | 113 ms | 59 ms |
| BlueStacks (x86_64) | depois | 80 ms | 86 ms | 32 ms |

O movimento paralelo não trouxe ganho nessa carga: integrar posição é uma parte mínima do quadro. No perfil do Moto G34 antes da mudança, a busca de alvo custava 24%, o envio de vértices 13% e a colisão de projéteis 16%.

Com 8.192 partículas no Moto G34, o caminho de GPU levava 37 a 39 ms por quadro porque copiava um float por vez para o buffer direto. Com a cópia em bloco ficou em 16,7 ms, igual ao desenho padrão, no limite de 60 Hz da tela. Ainda falta conferir a aparência e a estabilidade térmica em sessão longa.

### Colisão de projéteis

Mesma batalha, acelerações desligadas, média das fases 0 e 3. "Antes" já inclui a nova busca de alvo, medida de novo logo depois da versão nova.

| Aparelho | Projéteis, antes | Projéteis, depois | Quadro, antes | Quadro, depois |
|---|---|---|---|---|
| Moto G34 (ARM64) | 74,8 ms | 50,8 ms | 395 ms | 369 ms |
| BlueStacks (x86_64) | 26,4 ms | 12,7 ms | 84 ms | 67 ms |

No BlueStacks a versão nova teve cerca de 12% menos projéteis vivos durante a medição (8.300 contra 9.390). O custo por projétil caiu 46%. No Moto G34 a quantidade foi igual. `BulletCollisionTest` compara os acertos e a ordem com a implementação anterior.

### Atlas de texturas

O corpo das unidades e as formas de motor e sombra ficavam em páginas diferentes do atlas, e cada troca de página esvazia o lote de desenho. A tarefa `:tools:pack` agora separa as imagens `-full` e `-preview` em uma página própria, e tudo que é desenhado no mundo cabe em uma página de 4096. A tarefa avisa se o conteúdo voltar a transbordar (ocupação atual de cerca de 92%).

Média de duas fases, pacote de teste não depurável. Os FPS das seções anteriores vêm de um pacote depurável, que é mais lento.

| Aparelho | Unidades | FPS, antes | FPS, depois | Desenho, antes | Desenho, depois |
|---|---|---|---|---|---|
| Moto G34 (ARM64) | 500 | 16 | 60 | 51 ms | 7 ms |
| Moto G34 (ARM64) | 2.000 | 8 | 31 | 95 ms | 6 ms |
| Moto G34 (ARM64) | 8.000 | 4,7 | 6,6 | 76 ms | 7 ms |
| BlueStacks (x86_64) | 2.000 | 76 | 86 | 3,3 ms | 2,0 ms |
| BlueStacks (x86_64) | 8.000 | 16,6 | 20,4 | 4,5 ms | 3,0 ms |

O atlas reduzido de 2048, usado em GPUs Intel integradas ou limitadas, continua com as unidades divididas em várias páginas.
