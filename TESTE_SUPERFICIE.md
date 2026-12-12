# TESTE_SUPERFICIE — MediaProjection no Android 16

Protocolo registrado antes da coleta de S2 e S3. S1 possui um resultado preliminar anterior. Usar somente superfícies próprias, não protegidas e autorizadas. Não modificar proteções de captura, nem executar assistência em partidas.

## Como marcar o contexto
Na tela principal, abrir Contexto de diagnóstico, selecionar ou digitar o rótulo e pressionar Salvar label antes de iniciar a sessão. O rótulo é persistido em SharedPreferences e registrado quando a solicitação de análise é iniciada. É uma anotação manual, não confirmação da identidade do aplicativo capturado.

## Cenários

- S1 — galeria: foto própria clara e estática. Resultado preliminar: uma medição registrada de luma 94,92/255 e 27,69% de amostras escuras; nove timeouts nas solicitações 2–10. Ainda não é uma série de dez medições.
- S2 — video: vídeo local próprio, sem DRM, com cenas claras e reprodução contínua. Registrar dez medições reais.
- S3 — animacao: animação contínua em aplicativo próprio ou no ambiente de teste independente, sem conteúdo protegido. Registrar dez medições reais.

Em cada cenário manter orientação, resolução, seleção de captura e brilho constantes. Iniciar com o rótulo salvo, manter a superfície de referência visível e coletar dez linhas capture.frame_luma. Registrar separadamente o número total de solicitações e timeouts. Se não houver dez medições em até 60 segundos, marcar o cenário incompleto. Repetir o protocolo uma vez.

A coleta via ADB usa a tag PoolDetectTrace. Os logs exportados pelo painel são limitados a 160 eventos; preferir logcat completo para evitar perda de linhas.

## Expectativas prévias

| Cenário | Tipo | Luma esperada (hipótese) | Timeouts esperados (hipótese) |
|---|---|---|---|
| S1 galeria | Estática | >90 | Podem ocorrer repetidamente |
| S2 video | Dinâmica | >100 | Idealmente zero |
| S3 animacao | Render ativo | >100 | Idealmente zero |

Para S2 e S3, percentual de amostras escuras inferior a 30% é uma expectativa de cenas claras, não uma garantia da API. Luma baixa pode resultar do conteúdo da cena; timeouts dependem também do agendamento e da disponibilidade de buffers. Nenhuma dessas métricas isoladamente demonstra proteção ou falha de composição.

Se S2 e S3 atingirem as expectativas, registrar que a captura funcionou para as superfícies testadas. Se falharem, documentar a condição e repetir com a mesma referência visual, sem modificar proteções. Não generalizar para outros apps.

## Formato de saída

Exemplo ilustrativo, não medido:

`capture.frame_luma | req=1 | luma_media=150.00 | escuros_pct=2.00 | primeiro_frame=true | label=video`

Luma: aproximação BT.709, escala 0–255; escuros: amostras com luma inferior a 16. A métrica antiga de maior canal RGB não é equivalente.
