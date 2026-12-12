# TESTE_AB — Protocolo pré-registrado de captura Android

## Escopo
Medição de luminância antes do detector, em superfícies próprias ou autorizadas. Não alterar FLAG_SECURE, não contornar proteção de captura e não executar assistência durante partidas. Nenhum resultado foi coletado para este protocolo.

## Métrica e coleta
- Dez solicitações com frame copiado por cenário, em uma sessão identificável; repetir uma vez.
- Manter orientação, brilho, resolução, conteúdo e modo de compartilhamento constantes quando aplicável.
- `luma_media`: aproximação de luma BT.709 sobre RGB de 8 bits, amostra a cada 31 pixels. `escuros_pct`: proporção das amostras com luma inferior a 16.
- As métricas antigas de brilho e escuros baseadas no maior canal RGB não são numericamente equivalentes.
- `primeiro_frame=true`: primeiro frame medido na sessão, não o primeiro evento do ImageReader.
- `app_foreground=unknown`: não há API pública confiável para obter o pacote de outro app em foreground sem acesso especial. Identificar manualmente a cena no relatório; não conceder permissões adicionais.
- Capturar logs no CMD com ADB: `adb logcat -s PoolDetectTrace`. Se o ADB não estiver no PATH, usar seu executável na pasta platform-tools do SDK. O buffer do diagnóstico do app pode truncar eventos antigos.
- Exemplo ilustrativo (não medido): `capture.frame_luma | req=1 | luma_media=150.00 | escuros_pct=2.00 | primeiro_frame=true | app_foreground=unknown`.

## Cenários
Em cada cenário, usar uma superfície clara conhecida, autorizar a captura, confirmar que a cena prevista está visível antes de solicitar cada medição e coletar dez linhas. Encerrar a sessão ao terminar. Não coletar conteúdo pessoal ou protegido de terceiros.

| ID | Superfície | Controle |
|---|---|---|
| A1 | Foto colorida própria na Galeria | Foto clara fixa |
| A2 | Vídeo próprio não protegido | Cena clara, sem DRM |
| A3 | Superfície própria de teste com FLAG_SECURE, se disponível | Controle positivo de proteção: aceitar a ocultação da imagem e não tentar recuperá-la |
| A4 | Tela inicial com papel de parede claro, sem dados pessoais | Launcher |

## Matriz definida antes dos testes
Classificar um cenário como escuro se a média das dez medições de luma for inferior a 50. Uma superfície clara não protegida com média superior a 100 e menos de 30% de amostras escuras é um controle saudável. Valores intermediários ou inconsistentes são inconclusivos; não alterar os limiares após os testes.

| Cenários escuros | Interpretação | Próximo passo |
|---|---|---|
| Nenhum | Regressão não reproduzida nas condições testadas | Registrar condições; verificar repetibilidade |
| Só A3 | Compatível com a proteção esperada do controle próprio | Respeitar a proteção e encerrar esse ramo |
| A3 e A4 | Controle positivo escuro e anomalia possível no launcher | Verificar conteúdo e seleção da captura em superfície própria |
| A1, A2, A3 e A4 | Falha generalizada nas condições testadas, inclusive controles não protegidos | Investigar o pipeline próprio |
| Qualquer outro padrão | Inconclusivo | Repetir controles sem alterar limiares |

Frames escuros isoladamente não demonstram FLAG_SECURE nem identificam a causa da composição. Se não houver controle A3 próprio, registrar A3 como não executado, sem inferir resultado.
