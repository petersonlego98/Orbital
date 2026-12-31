# Orbital 3.0.5

## Equipar a nave

Abra o menu de módulos e selecione um encaixe tocando em qualquer parte do cartão. Os controles internos continuam com ações independentes. A disposição dos cartões e os textos foram revistos para os modos ARM e x86.

Em combate, acompanhe a carga do escudo perto do líquido e da munição. Os escudos receberam novos nomes e descrições, movimento enquanto estão ativos e efeitos de impacto próprios.

## Outras mudanças desde a 2.2.0

- Ajustes na movimentação das tropas e nos reforços do MOBA 5×5.
- Melhorias de campanha e expedições.
- Novos controles de exibição dos cosméticos do Fundador. As vendas permanecem desativadas.

## Instalação e atualização

- **Windows x64** — extraia todo o ZIP e execute `OrbitalSetup.exe` com a pasta `payload` ao lado. O instalador usa a conta atual e inclui o Java.
- **Android 7+** — instale o APK debug de código 305. Ele usa `com.orbital.peterson.debug`. Para atualizar uma cópia com a mesma assinatura, use `adb install -r Orbital-3.0.5-android-debug.apk`.
- Exporte sua campanha antes de atualizar. Se houver conflito de assinatura, desinstalar o aplicativo apagará os dados locais.
- O APK é depurável e foi compilado com `-PorbitalServicesOff=true`. Cloudflare, Supabase e Epic Online Services ficam desativados. Os recursos que dependem deles ficam indisponíveis.

## Conferir os arquivos

Baixe o arquivo `.sha256` correspondente na [release](https://github.com/petersonlego98/Orbital/releases/tag/v3.0.5). No PowerShell, execute `Get-FileHash -Algorithm SHA256 .\Orbital-3.0.5-android-debug.apk` ou substitua o nome pelo ZIP. O resultado deve coincidir com o valor publicado.

[Código-fonte da versão](https://github.com/petersonlego98/Orbital/tree/v3.0.5) · [Créditos e licenças](https://github.com/petersonlego98/Orbital/blob/v3.0.5/CREDITS.md)
