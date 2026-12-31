# Revisão documental do agente para G1 · Brasil · 2026-12-31.2

**G1 pendente. Cobertura ativa zero.** Em 31/12/2026 comparei o recorte nominal de FM analógica simplex terrestre no Brasil com os documentos acessíveis e com as decisões de produto. As 40 linhas, os 42 limites e as 517 expectativas documentais conferem no recorte analisado. A vigência, a interpretação das condições e a aceitação do oráculo dependem de revisão humana independente.

[Issue #34](https://github.com/guionardo/ham-config/issues/34) · [Handoff](https://github.com/guionardo/ham-config/issues/34#issuecomment-8260434638) · [Escopo v0.3](https://github.com/guionardo/ham-config/issues/32#issuecomment-8252489521) · [G0](https://github.com/guionardo/ham-config/issues/32#issuecomment-8252660820) · [Decisão BR-N04](https://github.com/guionardo/ham-config/issues/34#issuecomment-8259446136)

## Evidência para revisão

- [Fontes](fontes.tsv) registra as consultas desta rodada e liga cada ID ao comentário anterior. Os hashes identificam os bytes obtidos nesta rodada. O relatório distingue leitura direta, relato histórico e questões abertas. [Cadeia documental](fontes.md)
- [Segmentos](segmentos.tsv) identifica a posição nas tabelas XV e XVII, os limites, as marcas e a aplicação abreviada da edição. A última coluna registra a classificação independente da sonda interior para cada classe A, B e C.
- [Limites](limites.tsv) associa os vizinhos e os três resultados por classe. [Casos adicionais](casos.tsv) identifica o achado e o motivo esperado de cada cenário. O [checklist](checklist.md) reúne as decisões e os campos para registro separado.

### Integridade

Base da comparação [55f0121c0b5748976aa9629e47767cc93e695c31](https://github.com/guionardo/ham-config/commit/55f0121c0b5748976aa9629e47767cc93e695c31), PR #43. A [edição .2](../../../../app/src/test/resources/test-data/br-nominal/2026-12-31.2/README.md) é a referência imutável. O [manifesto](../../../../app/src/test/resources/test-data/br-nominal/2026-12-31.2/checksums.sha256) tem SHA-256 `af313e46fb80d6ff60b979fa593e5cb1af8354670be0f90e07bbd5b48e7899b4`.

- Recalculei os 11 hashes do manifesto e conferi a lista completa de arquivos. Os 11 coincidem. `segments.tsv` e `expectations.tsv` coincidem byte a byte com .1. O hash de `sources.tsv` da .1 coincide com o fixado em `BrazilNominalEvidenceTest`. Os nove IDs herdados conservam URL e digest, inclusive os dois campos de digest ausentes do DOU.
- Conferi a unicidade dos 16 IDs de fonte, 40 IDs de segmento e de expectativa, 42 frequências de limite e 19 IDs adicionais. Os 16 vínculos de evidência apontam para comentários existentes da #34. Os 64 registros de revisão cobrem exatamente os oito itens BR-N, as 16 fontes e as 40 linhas. As referências resolvem para fontes, arquivos ou linhas identificadas. Revisor, data e decisão estão vazios.
- Verifiquei a correspondência entre os limites, vizinhos, banda, tipo, localizador, estado e motivo em `coverage.tsv`. Cada caso adicional aponta para o segmento, par de vizinhos ou ausência de segmento que corresponde ao Hz informado.

### Método e cobertura

Extraí as células HTML por posição das tabelas XV e XVII do Ato 926, preservando vazios. Converti os três decimais de MHz em kHz inteiros e multipliquei por 1.000. Comparei os 80 extremos e as 280 células de modo, inclusive ausências, com a edição. Conferi visualmente as 40 linhas nas duas reproduções, incluindo observações, sinais dos deslocamentos, chamadas e notas. A ordem é C (CW), S (SSB), A (AM), F (FM), V (DV), D (digital), O (demais). O hífen indica ausência de marcas.

Derivei a classificação da coluna de aplicações, da marca FM e dos itens 3.1.3, 3.1.10, 6.1 e 7.1 antes de comparar os resultados. A guarda e os usos exclusivos prevalecem. Sem F, o achado é `MODE`. Com F, a aplicação prioritária exige verificar a condição. A chamada FM em V22 tem tratamento próprio. Demais interiores com F e sem conflito listado recebem `OPEN`. O significado de cada abreviação foi conferido com a observação correspondente.

| Sondas para A, B e C | Total | Resultado |
| --- | ---: | --- |
| 27 limites VHF e 15 UHF, cada um em −1, 0 e +1 Hz | 378 | 126 exatos `UNKNOWN`, 12 exteriores `OUTSIDE`, 240 adjacentes interiores |
| Uma sonda interior de cada linha | 120 | 78 VHF e 42 UHF |
| Total básico | 498 | 498 pares classe/Hz distintos, zero diferenças |
| Adicionais | 19 | Sete bordas, 11 interiores e um exterior. Zero diferenças de localização, achado, decisão documental e motivo |

Nos 498 pares, contei 144 `MODE`, 72 `REPEATER`, 18 `SATELLITE`, nove `GUARD`, 45 `PRIORITY`, 72 `OPEN`, 126 `UNKNOWN` e 12 `OUTSIDE`. Cada linha contribui com três sondas por classe, uma no interior e duas junto às bordas. Os 19 adicionais repetem frequências de propósito. A comparação de `expectedEngineDecision` e `reasonCode` foi semântica, com os cenários descritos em `cases.tsv`. A coluna de decisão descreve a supressão esperada no cenário, sem executar uma política BR no motor.

Nos adicionais, os quatro extremos externos e os três limites internos têm o mesmo motivo de borda. V04 e U07 confirmam a ausência de FM. V09 cobre prioridade sem evidência, V11 a entrada de repetidora, V19 a guarda e U12 o satélite. Em V18, 145.600.000 Hz mantém `OPEN` nos três cenários. A edição sem qualificação, o contexto ausente e o raster indeterminado impedem sugestão por motivos distintos. Em V22, a intenção muda o achado de `CALL_ONLY` para `CALLING`. O caso HF é exterior.

### BR-N03 e BR-N04 · leitura das condições

| Achado de conversa | Linhas | Interpretação a confirmar |
| --- | --- | --- |
| `OPEN` | V10, V16, V18, V22, V25, U01, U10, U13 | Oito sondas com FM e sem conflito listado naquele ponto. Em V22, 146.500.000 Hz é a sonda básica. A chamada em 146.520.000 Hz é uma exceção interior. |
| `PRIORITY` | V09, V12, V13, V14, U09 | Exigir ausência de interferência prejudicial às aplicações prioritárias (6.1). O item 6.4 dá precedência às emergências. Sem evidência suficiente, manter a condição indeterminada. |
| `MODE` | V01–V08, V17, U02–U08 | Dezesseis linhas sem F. V04 e U07 têm CSD. Em V17, APRS é digital. As chamadas de V05, V07 e U04 não conferem FM. |
| `REPEATER` | V11, V15, V21, V23, V24, V26, U11, U14 | Oito entradas ou saídas exclusivas. Os sinais indicam o deslocamento para a contraparte. V24 é saída com entrada acima, V26 é entrada com saída abaixo. |
| `SATELLITE` | V20, U12 | Exclusividade de satélite mesmo com F marcado. |
| `GUARD` | V19 | Guarda sem marcas. 145.795.000 Hz é interior. As duas bordas seguem BR-N04. |

A nota 6 de V01 admite modos necessários à comunicação via satélite e orienta evitar transmissão satelital abaixo de 144.002.500 Hz. A nota 7 de V09 trata da subida para a ISS em 144.490.000 Hz. A nota 3 de U05 permite ACDS em redes internacionais de pesquisa de propagação, sujeita à nota 3.1 e ao item 6.7.1. Essas exceções não estendem a fonia simplex. Os itens 6.5–6.9.1 tratam de aplicações específicas, inclusive IVG em frequências de repetidoras para ligação à rede.

**Limites.** A decisão do mantenedor cobre somente `lo < f < hi` por segmento. Os 38 pontos internos e quatro extremos exatos ficam `UNKNOWN / BOUNDARY_UNRESOLVED` na dimensão de segmento. Atribuição e classe exigem fundamento próprio. A titularidade normativa da borda pode permanecer aberta. Fora das bandas, `OUTSIDE_SCOPE` corresponde ao achado `OUTSIDE`, incluindo a fixture HF de 14.200.000 Hz.

**Raster.** Os itens 6.8 e 9.1 (tabela LII) regem repetidoras de fonia, com espaçamentos de 20 ou 30 kHz em VHF e 25 kHz em UHF. Os itens 6.9 e 10.1 (tabela LIII) regem IVG, com 15 kHz nas duas bandas. Essas regras não demonstram uma grade de conversa simplex. A frequência pontual de chamada também não estabelece uma série. Separar a grade de busca do rádio da exigência normativa. Onde a aplicabilidade for material e indeterminada, suprimir qualquer resultado positivo. Se uma restrição de modo ou uso depender da extensão da emissão, manter essa dimensão indeterminada até fundamentar a conclusão nominal.

**BR-N05.** Potência, largura ocupada, RF e avaliação da extensão espectral ficam fora do MVP. As obrigações permanecem documentadas no Ato 926, itens 5.1–5.2.1, e no RUE, arts. 9º, 12 e 70 do anexo. A avaliação dessas dimensões pertence à #35.

### Discrepâncias e decisões

| Evidência | Divergência ou lacuna | Tratamento proposto |
| --- | --- | --- |
| Seis HTMLs consolidados | Os bytes atuais têm hashes diferentes de .2. Sem os bytes históricos, a causa da diferença permanece aberta. | Registrar os novos digests em [fontes.tsv](fontes.tsv). Comparar o conteúdo relevante e pedir os arquivos históricos se for necessário atribuir o delta. |
| Cópia auxiliar SEI | O PDF obtido tem oito páginas físicas, com rodapés até 12/12. As páginas 7–8 estão presentes. | Registrar a contagem física e a impressa separadamente. Conferir o original completo. |
| Ato 3448 | O portal mostra 13/02/2026, anterior à assinatura de março. O próprio portal remete ao DOU de 13/03. Os itens 2.4 e 2.8 ainda citam 772 e 671. | Confirmar o BSE e a sucessão normativa. Preservar as referências históricas. |
| PDFF 789 e RUE 793 | A síntese de .2 destaca 5.282. A coluna brasileira também traz B9.2, radiolocalização em toda a faixa e outros usos compartilhados. Falta decidir a incidência da coordenação prévia em simplex. | Revisar [atribuições e coordenação](fontes.md) por subfaixa. Se houver condição nominal material sem evidência, bloquear o recorte atingido. |
| V09, V12, V13, V14, U09 | Só V09 tem caso adicional de falta de evidência. O requisito de 6.1 não especifica como o produto demonstraria a ausência de interferência. | Definir evidência aceitável ou manter as cinco linhas condicionais sem sugestão. Cobrir as demais em nova edição se necessário. |
| V22 e V18 | A tabela indica chamada em V22 sem marcar exclusividade. V18 usa o mesmo Hz para três cenários com contextos distintos. | Aceitar ou rejeitar o filtro de chamada como decisão de produto. Explicitar o estado de raster e o contexto em cada cenário. |
| Oráculo | Os 498 casos básicos usam a mesma classificação para A/B/C. Nos adicionais, há somente A e contexto ausente. O estado de raster aparece em `probeType`, sem campo independente. | Confirmar as premissas e a precedência dos motivos. Registrar os cenários por dimensão antes de qualquer exportação. |

Não identifiquei correção de frequência, máscara ou expectativa necessária a partir dos textos consultados. As diferenças de proveniência e as questões de interpretação ficam neste registro. Correção dos dados ou das expectativas exige edição irmã com hashes e changelog próprios.

### Verificação

Em 31/12/2026, no baseline indicado, executei `./gradlew testDebugUnitTest --tests 'org.hamconfig.curation.BrazilNominal*'` e `./gradlew test`. Ambos terminaram com `BUILD SUCCESSFUL`. Os XMLs da suíte completa registraram 228 testes debug e 228 release, zero falhas, erros ou ignorados. A primeira tentativa encontrou o cache Gradle somente leitura. A repetição com acesso ao cache local passou. Os testes exercitam as fixtures de curadoria e o código existente. O confronto com as fontes foi separado. Sem validação de dispositivo, UI ou transmissão.

Para repetir as verificações locais, execute `sha256sum -c checksums.sha256` no diretório da edição e os dois comandos Gradle na raiz. Para a comparação documental, confira os hashes das consultas, as tabelas e as sondas acima. Se os bytes mudarem, registre a nova consulta separadamente. A [revisão humana](checklist.md) continua pendente.
