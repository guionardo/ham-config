# Revisão humana independente · G1 pendente

Use este roteiro com a [edição 2026-12-31.2](../../../../app/src/test/resources/test-data/br-nominal/2026-12-31.2/review-status.tsv), a [cadeia documental](fontes.md) e o [relatório](README.md). A pessoa responsável pela revisão deve conhecer a regulamentação brasileira e registrar seu próprio confronto. A autenticação pelo mantenedor e a decisão de recorte são evidências anteriores.

## Registro a preencher em aditamento separado

- Revisor, função, independência em relação à curadoria, data e fuso da revisão.
- Edição, SHA-256 do manifesto, commit de referência, data de corte das fontes, início e fim da janela proposta, próxima revisão e eventos que exigem retirada ou reavaliação.
- Escopo preciso por território, classe, faixa, segmento, modo, finalidade e condição. Listar exclusões e pontos ou intervalos suprimidos.
- Para cada ID de fonte, linha, condição e grupo de sondas, registrar localizador, evidência consultada, interpretação própria, diferença encontrada, impacto, decisão e justificativa.
- Decisão por item e para o recorte total. Usar **aceito**, **rejeitado** ou **pendente**, com data e identificação do responsável. Anexar a decisão explícita sobre o oráculo. Registrar conflitos e providências antes de eventual aprovação de G1.

Modelo de linha para o aditamento, com os campos em branco até a revisão.

| ID | Documento, versão e localizador | Conclusão independente | Divergência e efeito na cobertura | Decisão e justificativa | Revisor e data |
| --- | --- | --- | --- | --- | --- |
| | | | | | |

## Fontes · 16 decisões separadas

Para cada ID, conferir a identidade, origem, data, tipo de artefato, bytes e digest quando disponíveis, autor da autenticação, publicação, alterações e alcance. Registrar a diferença entre a fonte primária e as evidências auxiliares. Os links e as instruções de obtenção estão em [fontes.md](fontes.md).

| ID | Pergunta para o revisor | Decisão |
| --- | --- | --- |
| dou826 | A página 5 e o código impresso identificam o processo e o início de efeito? | |
| dou926 | A página 16 corrige apenas a numeração? | |
| ato926 | A versão consolidada acompanha o original e as duas retificações? A redação efetiva se aplica na data de corte? | |
| ato926-transcription | O SEI 11458378 / 70776DC2 confirma a íntegra? O texto fornecido reproduz as tabelas e o digest registrado? | |
| sei11471596 | O SEI 11471596 / BBD9345D confirma a correção da tabela XX e a renumeração sem alteração de XV e XVII? | |
| bse11471596-transcription | A mensagem corresponde aos dois blocos oficiais? Qual é a proveniência verificável? | |
| ato926-arpa-pdf | As pp. 12–15 reproduzem as linhas e notas do original? | |
| ato926-sei-preview-pdf | A cópia parcial nas pp. 7–8 coincide com o original? Há diferença de paginação ou conteúdo? | |
| pdff789 | O anexo vigente confirma os seis intervalos, as notas brasileiras, os usos compartilhados e as condições específicas? | |
| res792 | Qual publicação aciona o art. 7º? Qual o alcance do art. 1º, LX, e do art. 4º? | |
| rgst777 | Os prazos e as alterações preservam os arts. 274–285? Confirmar os Acórdãos 202 e 321. | |
| rue793 | A substituição da 671 e os arts. 68, 71–73 e 74–83 do anexo afetam quais condições do recorte nominal? | |
| ato3448 | Quais os efeitos dos itens 4, 5, 8, 10 e 11? As referências a 772 e 671 têm efeito material após a sucessão? | |
| ato3448-official-pdf | O BSE de 13/03/2026 e o DOU confirmam o marco e a identidade do ato? | |
| ato3448-transcription | O SEI 15307586 / A2F1D36F confirma os trechos relevantes? A transcrição e o digest correspondem ao material fornecido? | |
| cp39-2026 | A minuta permanece proposta? Há publicação posterior com efeito material sobre a classe declarada? | |

## Segmentos · 40 decisões separadas

Emitir uma decisão por ID na [matriz](segmentos.tsv) com o correspondente registro `ROW` de `review-status.tsv`. Confrontar cada posição com o original autenticado e a retificação. Para cada linha, verificar os dois extremos em Hz, sete marcas inclusive vazias, observação, prioridade ou exclusividade, exceções, notas e sinais dos deslocamentos. Confirmar a sonda e as duas adjacências para as três classes, inclusive o motivo quando a classificação depende de uma condição. Registrar cada diferença por coluna. Os grupos abaixo orientam a leitura individual.

- [ ] V01–V08 e U02–U08. Conferir ausência de FM, CSD em V04/U07, notas 3, 3.1 e 6, chamadas V05, V07 e U04. V07 e U04 têm chamada no limite inferior.
- [ ] V17. Confirmar a distinção entre APRS e fonia analógica.
- [ ] V09, V12, V13, V14 e U09. Verificar cada aplicação prioritária e a condição impeditiva.
- [ ] V10, V16, V18, V22, V25, U01, U10 e U13. Confirmar ausência de conflito listado nas sondas e delimitar a exceção V22.
- [ ] V11, V15, V21, V23, V24, V26, U11 e U14. Conferir exclusividade e direção de cada par.
- [ ] V19, V20 e U12. Conferir guarda e satélite exclusivo, inclusive onde FM está marcado.

## Condições · decisões por questão

| Questão | Pergunta objetiva e consequência da incerteza material | Decisão |
| --- | --- | --- |
| Classe e território | A tabela I e RGST 274–277 sustentam A/B/C para as duas bandas no contexto doméstico declarado? Quais situações exigem informação adicional? Contexto ou classe desconhecidos impedem sugestão. | |
| Limites | Aceita `lo < f < hi` como recorte de produto e `UNKNOWN / BOUNDARY_UNRESOLVED` nos 42 pontos? A questão jurídica de inclusividade pode ficar aberta sob esse recorte. | |
| Raster | Há fonte vinculante para grade de simplex terrestre, por segmento ou aplicação? Identificar dispositivo, intervalo, origem, passo e exceções, ou justificar inaplicabilidade. Em caso de dúvida material, indicar os pontos a suprimir. | |
| Prioridade | Para cada uma das cinco linhas, que evidência permite satisfazer 6.1? Uma declaração basta? Registrar o tratamento de ausência, negativa e incerteza. Sem evidência suficiente, manter a condição e suprimir. | |
| Emergências | Como preservar a precedência de 6.4 sem estender o recorte ordinário? | |
| Notas 3, 6 e 7 | As exceções são limitadas às finalidades especificadas? Confirmar 144.002.500 Hz e 144.490.000 Hz e o efeito da nota 3.1 em U05. | |
| Chamada | Aceita a restrição de produto em 146.520.000 Hz? Confirmar `CALL_ONLY` para conversa e `CALLING` para chamada explícita, sem sugestão ordinária. A tabela não marca exclusividade nesse ponto. | |
| Compartilhamento | As notas 5.278, 5.279A, 5.281, 5.282 e B9.2 e o Ato 5171 alteram alguma conclusão nominal? Examinar U01, U09, U10, U12 e U13, inclusive 433,75–434,25 MHz. | |
| Coordenação | O RUE 79–83 impõe condição por frequência ou localização a este recorte? Indicar exceção ou evidência exigida. Se material e indeterminada, delimitar a supressão. | |
| Dependência da emissão | Alguma restrição de modo ou finalidade depende da extensão da emissão? Se a conclusão nominal não puder ser demonstrada separadamente, indicar a dimensão indeterminada. | |
| Operação | A distinção entre escolha nominal, canal livre, licença e condições de operação está explícita? Conferir Ato 3448, itens 5 e 10.3. | |

## BR-N01 a BR-N08 · fechamento do registro

- [ ] **N01** Confirmar originais, atos de publicação, autenticação e retificações.
- [ ] **N02** Assinar a cadeia de vigência, alterações, condições e janela de aplicação por faixa.
- [ ] **N03** Registrar 40 decisões de linha, incluindo as 80 extremidades, 280 células e todas as observações.
- [ ] **N04** Aceitar ou rejeitar o recorte derivado e registrar as questões materiais de raster. Confrontar cada linha de [limites](limites.tsv) com `coverage.tsv` e os resultados adjacentes.
- [ ] **N05** Confirmar exclusão de potência, largura ocupada, RF e avaliação da extensão espectral. Manter essas dimensões como não avaliadas. Referências Ato 926, itens 5.1–5.2.1, e RUE, anexo, arts. 9º, 12 e 70.
- [ ] **N06** Confirmar classe declarada e presença no Brasil. Excluir inferência de indicativos, ambiguidades das tabelas II/III, visitantes e equivalências. Registrar o monitoramento da CP 39.
- [ ] **N07** Distinguir orientação voluntária de condições nacionais. Confirmar ausência de planos consultivos e de verificação de ocupação pelo produto.
- [ ] **N08** Assinar ou rejeitar o oráculo independente. Registrar o resultado dos 378 casos de borda e 120 interiores por classe. Conferir os 19 IDs de [casos](casos.tsv) contra `cases.tsv`, incluindo propósito, contexto, achado, decisão e motivo. Em V18, distinguir cenário nominal, contexto ausente e raster desconhecido. Em V22, confirmar as duas finalidades. Preservar 14.200.000 Hz fora do recorte.

G1 depende da decisão humana documentada. Os itens de codificação descritos em [encoding-contract.md](../../../../app/src/test/resources/test-data/br-nominal/2026-12-31.2/encoding-contract.md) pertencem à integração posterior. A falta de evidência material exige delimitar o recorte pendente. A aprovação da revisão, se ocorrer, deve constar de um novo registro. Se houver correção de dados, publicar nova edição imutável com justificativa, changelog e hashes.
