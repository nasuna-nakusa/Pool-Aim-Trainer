# AlphaPoolAssist 1.1.0
Projeto original Kotlin/C++ para Android ARM64, sem chave e sem código de terceiros do APK. Usa OpenCV SDK oficial, captura autorizada do Android e Canvas. Não depende de rede; INTERNET e OkHttp constam apenas para atender à especificação, sem chamadas HTTP implementadas.

## Módulos
2. Gradle, Manifest, Application, MainActivity, estado StateFlow.
3. CMake e JNI; visão HSV/Hough e geometria ghost ball; `render_imgui.cpp` retorna dados de renderização, sem dependência ImGui.
4. VisionService: único consumidor da autorização de captura, ImageReader RGBA, até 30 solicitações por segundo, leitura de stride e cleanup.
5. OverlayService: Canvas, painel móvel e opções. Ranking geométrico considera corte, distância e obstáculos; não é probabilidade de acerto.
6. Canvas escolhido; nenhum contexto EGL offscreen criado. EGL/GLES ligados para expansão futura.
7. Build abaixo.

## Preparar e compilar
JDK 17, Gradle 8.7, Android SDK 34, NDK 26.3.11579264, CMake 3.22.1. A partir da raiz, em Linux/macOS (ou Git Bash com ferramentas equivalentes):
```sh
sdkmanager "platforms;android-34" "build-tools;34.0.0" "ndk;26.3.11579264" "cmake;3.22.1" "platform-tools"
curl -fL https://github.com/opencv/opencv/releases/download/4.10.0/opencv-4.10.0-android-sdk.zip -o opencv.zip
printf '%s  %s\n' '464d55abe64b53af3aeb73197cf4620535abd909916d06e6a8b7c32712013966' opencv.zip | sha256sum -c -
unzip -q opencv.zip -d .opencv-tmp
mv .opencv-tmp/OpenCV-android-sdk app/src/main/cpp/opencv
# Gradle 8.7 já instalado (ou abrir projeto no Android Studio)
gradle wrapper --gradle-version 8.7
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Se o wrapper não existir, gere-o com Gradle 8.7; não há binário do wrapper no ZIP. `ANDROID_HOME` deve apontar para o SDK. Não execute comandos de movimentação se já existir um diretório opencv.

## Teste local da geometria
```sh
c++ -std=c++17 -Iapp/src/main/cpp tests/physics_test.cpp app/src/main/cpp/physics.cpp -o /tmp/alpha_physics_test
/tmp/alpha_physics_test
```

## Checklist
- Abrir, Start, autorizar sobreposição e projeção de tela inteira.
- Verificar notificação e painel; arrastar cabeçalho, expandir menu, testar Stop.
- Testar em uma mesa de treinamento com fundo uniforme e bolas separadas.
- Confirmar limites, bola branca única, tipos e posição das linhas. Verificar rotação e encerramento da captura.
- Comparar saída com imagens anotadas; não há calibração com capturas reais do jogo.

## Diagnóstico
- OpenCV não encontrado: conferir `app/src/main/cpp/opencv/sdk/native/jni/OpenCVConfig.cmake`.
- EGL: esta versão não cria contexto EGL; se a falha surgir em expansão ImGui, verificar contexto corrente e superfície.
- Permissão: autorizar exibição sobre apps e aceitar captura; não reutilizar token após parar.
- JNI: `adb logcat -s AndroidRuntime PoolVision`; verificar ABI arm64 e nomes `NativeBridge`.
- Frame drop: diminuir resolução de análise (input_width em vision_config.hpp) ou aumentar intervalo em VisionService.

## Limitações
Reconhecimento heurístico para mesas aproximadamente retangulares 2:1; não há detecção automática de grupo do jogador, nem calibração por temas. A classificação HSV pode falhar com sombras, bolas verdes, sobreposição ou linhas do próprio overlay. Ricochete estimado com reflexão geométrica, sem dinâmica completa, força, atrito ou spin. Captura de janela isolada e conteúdo protegido não suportados; desenho depende de correspondência de aspecto da tela inteira. Não há controle de toque sobre outro app. Desempenho e APK não validados em dispositivo. Não copia bibliotecas ou assets do MR3EB.

## Versão 1.1.0 — Android CI
No GitHub, abra Actions > AlphaPoolAssist Android e uma execução concluída com sucesso. Baixe o artefato AlphaPoolAssist-1.1.0-arm64-debug, extraia o APK e instale no Android ARM64. O grupo permanece manual; a detecção e a física são estimativas ainda sem calibração real. A compilação não comprova funcionamento em dispositivo.

## 1.1.1
Segmentação independente para mesas verdes e azuis, com diagnóstico visível de captura, mesa, bolas e planos. O painel deve ficar fora da superfície analisada sempre que possível. Bolas encostadas, elementos sobrepostos e efeitos visuais podem impedir o reconhecimento. A detecção não foi validada em dispositivo físico.

## 1.2.0 — módulos 14–20
Calibração HSV por K-means circular e seleção geométrica; controles runtime persistidos; debug local com cinco PNGs e exportação manual; painel minimizável e região ignorada. A prévia usa o último frame Debug, não uma captura da tela de configuração. O detector não aprende automaticamente todas as cores de bolas: só registra observações visíveis, e parâmetros físicos fixos continuam separados. Caminho A: captura autorizada e sobreposição externa. Caminho B: não implementado. Não há injeção nem leitura de memória do jogo.

## 1.2.1
Permite escolher captura de uma janela de aplicativo no Android compatível. Para diagnóstico, Mostrar desenho desliga apenas a renderização; Capturar debug limpo desliga desenho, minimiza menu e habilita debug. Exportar Debug congela as próximas gravações até reativar Debug. O PNG de bolas anota W (percentual de branco estrito), N (percentual claro neutro) e R (raio) dos candidatos claros. Não infere a posição da branca quando está encoberta. Captura de janela requer validação de alinhamento em tela cheia.

## 1.2.2 — diagnóstico copiável
Botões Diagnóstico e Copiar no painel e na tela principal. Relatório textual local inclui versão, dispositivo, API, permissão, estado de captura, dimensões, strides, contadores, latência, FPS médio, resultado da visão, calibração e eventos recentes. Não inclui imagens nem identificadores de conta. O Android define se oferece captura de aplicativo ou tela inteira; não é obrigatório selecionar aplicativo individual. A classificação e a previsão permanecem inalteradas até obter evidências reproduzíveis. Menu com rolagem para telas horizontais.
