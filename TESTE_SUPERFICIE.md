# TESTE_SUPERFICIE — MediaProjection no Android 16

## Escopo e histórico
Protocolo original registrado antes de S2/S3; revisão 3 registrada após a coleta preliminar de S2 e antes de S3. Usar somente superfícies próprias, autorizadas e não protegidas. S3 utiliza uma cena 3D própria, sem assistência durante partidas de terceiros. Não modificar proteções, acessar memória ou aplicar hooks.

## Contexto e coleta
Na tela principal, abrir Contexto de diagnóstico, digitar o rótulo, pressionar Salvar label antes de iniciar a sessão. O rótulo é manual e não verifica a identidade do app capturado.
- Obter dez medições válidas por cenário, correspondentes a dez solicitações consecutivas bem-sucedidas quando possível. Registrar timeouts separadamente.
- Manter resolução, orientação, seleção da captura e iluminação da cena constantes. Se não houver dez medições em 60 segundos, registrar cenário incompleto.
- Dez frames geram nove diferenças comparáveis, desde que o contexto e a resolução não mudem. Excluir NA da média. Não substituir timeout por luma zero.
- Repetir uma vez com a mesma referência visual.
- Para preservar as dez linhas, usar o logcat completo com a tag PoolDetectTrace: adb logcat -s PoolDetectTrace. O painel retém somente 160 eventos.

## Cenários
S1 — galeria: foto própria clara e estática. Resultado preliminar registrado: uma medição de luma 94,92 e 27,69% de amostras escuras; nove timeouts observados nas solicitações 2–10. Variação não medida. Série incompleta.

S2 — video: vídeo local próprio, sem DRM. Resultado preliminar rotulado: cinco frames (req 31–35), luma média 67,668, escuros médios 18,038%, nenhum timeout nesse trecho. Diferenças retrospectivas calculadas sobre valores arredondados: 1,24; 1,03; 5,69; 0,21; média 2,0425 pontos. Série incompleta.

S3 — 3d_render: cena 3D própria não protegida, renderizada continuamente (por exemplo, geometria 3D com iluminação e câmera animada em uma cena de teste OpenGL ES ou Vulkan). Usar uma sequência conhecida com mudança deliberada de brilho e um controle estático da mesma cena. Salvar rótulo 3d_render. Coletar dez medições válidas durante a animação; depois repetir com a cena estática como controle separado (rótulo 3d_static). Não executar em partidas de terceiros.

## Expectativas S3 prévias
| Métrica | Cena 3D própria dinâmica | Controle estático próprio |
|---|---|---|
| luma_media | >50, dependente da cena | >50, dependente da cena |
| escuros_pct | <40%, dependente da cena | <40%, dependente da cena |
| var_luma_vs_anterior média | >2 pontos, se a cena variar deliberadamente o brilho | Próxima de zero |
| Timeouts | Idealmente zero | Podem ocorrer |

## Matriz final (hipóteses, não resultados)
| Cenário | Superfície | Luma | var_luma | Timeouts | Expectativa |
|---|---|---|---|---|---|
| S1 galeria | Estática | ~95 | ~0 se houver frames comparáveis | Podem ocorrer | Captura de cena estática |
| S2 video | Vídeo dinâmico | ~67 | >2 na referência já observada | Idealmente zero | Captura com mudanças de luma |
| S3 3d_render | Cena 3D própria | >50 | >2 para referência com brilho variável | Idealmente zero | Captura de mudanças de luma da cena própria |

## Regras de interpretação fixadas antes de S3
- Dez medições, média das nove diferenças >2 e zero timeouts: evidência de atualização de luma na cena 3D própria testada. Não extrapolar para outros aplicativos nem para latência em tempo real.
- Diferença zero: luma média constante; não comprova congelamento. Verificar a referência visual conhecida no ambiente próprio.
- Timeouts: ausência de frame aceito na janela da solicitação; não comprova ausência de emissão pela superfície, falha de compositor ou proteção.
- Valores fora das expectativas: registrar como tais, sem inferir causa. Repetir com a referência própria, sem alterar proteções.
- S1/S2 permanecem incompletos até dez medições; não preencher dados ausentes.

## Formato de saída
Exemplo ilustrativo:
`capture.frame_luma | req=2 | luma_media=72.80 | escuros_pct=16.00 | var_luma_vs_anterior=5.60 | primeiro_frame=false | label=3d_render`

Luma: aproximação BT.709, 0–255. Escuros: amostras com luma inferior a 16. Variação: diferença absoluta entre as médias de dois frames medidos consecutivamente no mesmo contexto e resolução. NA no primeiro frame comparável e após mudança de contexto ou resize. A métrica não compara pixels individualmente nem estima FPS ou latência.
