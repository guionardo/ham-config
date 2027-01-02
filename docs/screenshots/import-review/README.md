# Prévia de CSV e revisão da configuração · #26

Qualificação em 1 e 2 de janeiro de 2027 na branch `feat/26-import-preview-and-review`.
O APK foi compilado e instalado a partir de `bfd9ac1f9a017b6704c1641fe978b6c35a0d6f8d`
com a árvore limpa. Após a compilação, o ajuste no roteiro Python e estas
evidências foram as únicas mudanças. O código Android e os testes JVM
correspondem ao commit qualificado.

## Ambiente e resultados

- AVD dedicado `ham26`, `emulator-5566`, Android SDK built for x86,
  Android 8.0.0 (API 26). Ham Config debug 0.1.0, versionCode 1.
- Retrato compacto em 720 × 1280 dp (240 dpi), PNG de 1080 × 1920.
  Paisagem ampla em 1280 × 720 dp (160 dpi), PNG de 1920 × 1080.
  O tema escuro foi aplicado na atividade de simulação.
- `./scripts/verify.sh` passou. O Gradle executou a limpeza, os testes,
  a montagem dos APKs debug e release e o lint vital de release.
  Foram 306 testes por variante, sem falhas, erros ou testes ignorados.
  A suíte inclui CHIRP, protocolos, proteção de backups, journal,
  recuperação, comparação de configurações e falha de leitura de verificação.
- `adb -s emulator-5566 install -r app/build/outputs/apk/debug/app-debug.apk`
  instalou o APK debug. `python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'`
  passou nos 9 testes do utilitário de captura.
- `python3 scripts/review_ui_test.py --serial emulator-5566` passou nos
  quatro cenários em inglês, no layout amplo. A primeira execução procurou
  apenas parte do rótulo de posição duplicada. A segunda passou em três
  cenários e excedeu o limite de 25 segundos na confirmação de gravação.
  Com o rótulo completo e o limite de 55 segundos, a execução integral passou.

## Evidências

A atividade de depuração abriu os cenários com dados sintéticos do UV-5R.
A navegação usou os limites dos elementos na hierarquia. Para cada PNG,
`scripts/capture-ui.sh capture` verificou o foco em Ham Config, o título,
os marcadores do estado e a estabilidade da hierarquia antes e depois da
captura. Inspecionei cada imagem na resolução original, conferindo conteúdo,
tema, orientação, legibilidade e ausência de sobreposições externas.
Publiquei as 13 imagens com `publish --visual-confirmed`. Os diálogos
ocupam a tela inteira e cobrem a navegação da tela de canais.

| Layout, tema e idioma | Estado observado | Evidência | Hierarquia e inspeção visual |
|---|---|---|---|
| Compacto escuro, pt-BR | 3 canais, 1 posição ocupada, Mesclar e Substituir | [compact-dark-csv-preview-pt-br.png](compact-dark-csv-preview-pt-br.png) | Passou |
| Compacto escuro, pt-BR | Revisão de 3 canais e ação Salvar imagem local | [compact-dark-review-draft-pt-br.png](compact-dark-review-draft-pt-br.png) | Passou |
| Compacto escuro, pt-BR | CALL146 de 000 para 002 e 4 exclusões após rolagem | [compact-dark-review-replace-pt-br.png](compact-dark-review-replace-pt-br.png) | Passou |
| Compacto claro, en-US | Posição 1 duplicada, aviso de preservação e somente Cancel | [compact-light-csv-invalid-en.png](compact-light-csv-invalid-en.png) | Passou |
| Compacto claro, en-US | 3 canais, 1 posição ocupada, Merge e Replace | [compact-light-csv-preview-en.png](compact-light-csv-preview-en.png) | Passou |
| Compacto claro, en-US | 2 adições, 1 modificação e Apply to draft | [compact-light-review-merge-en.png](compact-light-review-merge-en.png) | Passou |
| Compacto claro, en-US | Imagem, aviso de gravação e squelch de 3 para 5 | [compact-light-write-confirm-en.png](compact-light-write-confirm-en.png) | Passou |
| Amplo escuro, pt-BR | 3 canais, conflito na posição 001 e opções de importação | [wide-dark-csv-preview-pt-br.png](wide-dark-csv-preview-pt-br.png) | Passou |
| Amplo escuro, pt-BR | 1 adição, 1 alteração com RX/TX antes e depois, Aplicar ao rascunho | [wide-dark-review-replace-pt-br.png](wide-dark-review-replace-pt-br.png) | Passou |
| Amplo escuro, pt-BR | Imagem, aviso de gravação e squelch de 3 para 5 | [wide-dark-write-confirm-pt-br.png](wide-dark-write-confirm-pt-br.png) | Passou |
| Amplo claro, en-US | 3 canais, conflito na posição 001 e opções de importação | [wide-light-csv-preview-en.png](wide-light-csv-preview-en.png) | Passou |
| Amplo claro, en-US | 2 adições, 1 modificação e Apply to draft | [wide-light-review-merge-en.png](wide-light-review-merge-en.png) | Passou |
| Amplo claro, en-US | Imagem, aviso e ausência de original comparável | [wide-light-write-unknown-en.png](wide-light-write-unknown-en.png) | Passou |

## Comportamento e limites

O roteiro verificou que a prévia inválida bloqueou as ações de importação
e que o cancelamento deixou seis canais e três ajustes. A confirmação da
mesclagem passou de seis para oito canais. A substituição deixou três.
O cancelamento da confirmação de gravação retornou à lista de três canais.
Em uma sequência separada, cancelar a revisão da mesclagem manteve os seis
canais originais. A comparação da importação usa o rascunho atual. A
revisão para salvar ou gravar usa a imagem de origem da sessão quando
disponível.

A simulação usa o codec e o planejador de produção com estado em memória.
A seleção de um arquivo real pelo seletor Android, a persistência em disco,
a recuperação após reinício e o fluxo com USB, firmware e rádio reais
ficaram fora da validação visual. Os testes JVM cobrem a lógica de
persistência e segurança. A qualificação física pertence à #27.
A matriz combinou inglês com tema claro e pt-BR com tema escuro.

Ao encerrar, confirmei o retorno a en-US, tema claro, retrato, 1080 × 1920,
420 dpi e rotação automática. O launcher do emulador apresentou um erro
após a restauração das dimensões. O AVD foi desligado após a conferência
das configurações.
