# Pool-Aim-Trainer

## AlphaPoolAssist 1.2.2 (nova versão)
Projeto Android ARM64 em Kotlin e C++/OpenCV: [código-fonte e instruções](AlphaPoolAssist/README.md).

**APK:** [AlphaPoolAssist Android — GitHub Actions](https://github.com/nasuna-nakusa/Pool-Aim-Trainer/actions/workflows/alpha-android.yml). Abra a última execução bem-sucedida, baixe o artefato `AlphaPoolAssist-1.2.2-arm64-debug`, extraia o ZIP e instale `AlphaPoolAssist-1.2.2-arm64.apk`.

Versão experimental, sem chave; reconhecimento e física ainda exigem calibração. Android 8+ ARM64. A versão Kotlin anterior permanece na raiz para preservar o histórico e o código.

---

# Pool Aim Pro

Simulador independente de bilhar para Android 8.0+ (API 26). Kotlin e Jetpack Compose, sem acesso à internet ou a outros aplicativos.

## Recursos
- Mira estendida e previsão de trajetórias com colisões, tabelas e caçapas.
- Auto Aim: busca tacadas diretas com geometria ghost ball, verifica obstáculos e simula forças candidatas.
- Ângulo, força e efeito lateral ajustáveis. O efeito é aproximado e atua nos ricochetes.
- Toque para mirar, arraste bolas para reposicioná-las e toque em Tacar para simular.
- Reinicie a mesa para repetir o treino.

Não reproduz integralmente a física de outros jogos. Não modifica APKs, não lê memória, não captura tela sem autorização do sistema e não automatiza toques. Não implementa regras completas de partidas.

## Sobreposição manual (Android)
1. Toque em Ativar mira flutuante e autorize exibição sobre outros apps nas configurações do Android. Volte e toque novamente.
2. Abra o aplicativo de bilhar manualmente. Após girar a tela, recalibre.
3. No menu flutuante, toque em Mesa e marque dois cantos opostos do campo de jogo. Arraste o texto de status para mover o painel.
4. Marque Branca e Bolas; escolha Mirar ou Auto. Ajuste força e efeito. A mira é estimada, não sincronizada com o jogo.
5. Toque em Jogar para permitir toques no app abaixo; Editar para voltar à calibração; Fechar para encerrar a sobreposição. Se as bolas mudarem de posição, use Limpar e marque novamente.

Alguns apps bloqueiam sobreposições; não há tentativa de contornar essa proteção. O funcionamento depende do dispositivo e das permissões. Verifique as regras do jogo antes de usar em partidas.

## Instalação
1. Abra a aba Actions do repositório e selecione uma execução bem-sucedida de Pool Aim Pro (legado).
2. Baixe o artefato Pool-Aim-Pro-1.4.3-legacy (ZIP), extraia Pool-Aim-Pro-1.4.3-legacy.apk e instale no Android.
3. O APK é de desenvolvimento, assinado com chave debug; não é uma publicação na Play Store.

## Desenvolvimento
JDK 17, Gradle 8.9, Android SDK 35. Abra no Android Studio ou execute:
```sh
gradle testDebugUnitTest assembleDebug
```

## Testes
Testes JVM para colisão, ricochete, caçapa, busca de tacada e reposicionamento. A compilação automatizada executa os testes antes de disponibilizar o APK.

## Visão experimental (1.3)
Ative Visão automática na atividade, conceda a permissão de captura do Android e abra uma mesa. Detectar analisa um quadro local; Visão contínua repete a análise a cada três segundos. O painel é ocultado brevemente para a captura, sem salvar ou enviar imagens. Reconhecimento heurístico de tecido uniforme, componentes circulares e cores; não há modelo treinado nem validação com capturas reais. Bolas próximas, sombras, tacos, temas e bolas da cor do tecido podem causar erros. O grupo próprio não é inferido da mesa: use Grupo no painel para indicar lisas/listradas. A captura protegida pelo Android não é contornada.

## 1.3.1 (legado)
Painel com identificação de versão e relatório copiável. Em caso de branca ambígua, conserva candidatos e permite confirmação manual no treino, sem inventar a posição. Os APKs do projeto novo e legado agora têm nomes distintos. O reconhecimento automático não foi validado em dispositivo.

## 1.3.2 (legado)
Abertura morfológica da máscara de componentes para reduzir conexões finas entre objetos; raio do kernel proporcional à escala estimada da mesa. Diagnóstico registra componentes e rejeições por tamanho, forma e proximidade de caçapas. Teste sintético de discos conectados por linha fina. Não houve alteração de limiares HSV, nem validação no aparelho; objetos encobertos e aglomerados continuam podendo falhar.

## 1.3.3 (legado)
Adiciona votação circular por gradientes independente das dimensões dos componentes; mantém classificação conservadora e diagnóstico de candidatos. Evita apagar a calibração por mudanças de tamanho da janela sem mudança de resolução/orientação da tela. O relatório é atualizado ao copiar. Testes sintéticos de círculos conectados e imagem uniforme. A detecção automática continua experimental, sem validação em dispositivo físico.

## 1.3.4 (legado)
Distingue exceções internas de ausência de candidatos e timeout de captura. Relatório textual informa estágio, exceção, dimensões/stride, brilho amostrado, tempo e motivos de rejeição da mesa. Não salva imagens. Não altera filtros de reconhecimento.

## 1.3.5 (legado)
Distingue ângulo manual, plano simulado e leitura de uma linha visual contínua. A análise de uma imagem não reutiliza o ângulo anterior quando não há guia confiável. Registra comprimento, cobertura e consistência da classificação. O modelo físico e a identificação de bolas ainda são aproximados; não confirma força, efeito ou sincronização em tempo real. Testes sintéticos de linha para a esquerda e ausência de linha.

## 1.4.0 — Pool Aim Pro
Motor original Kotlin, sem JNI: planejamento independente de mira visual, até quatro rotas verificadas por simulação e busca de uma tabela, painel minimizável de 56dp, posição persistida, cache de mesa com revalidação, captura e visão em workers separados com fila limitada, votação circular otimizada, classificação temporal com seis votos em dez e diagnóstico por etapa. Grupo selecionado manualmente; não é inferido só pela saída de uma bola. Candidatos ambíguos persistentes permanecem UNKNOWN até evidência suficiente. Física aproximada, meta de 100ms não verificada em dispositivo. O processamento já era em 960x432; o painel fica brevemente oculto antes de uma captura limpa, sem necessidade de recortar a sua área. Testes de rota, rastreamento e cache no CI.

## 1.4.1
Branca fora do voto, retenção por três observações, fallback conservador perto da posição anterior; voto de seis observações; consistência calculada depois do rastreamento. Cache de 30 frames com validação, processamento 640px e amostra de 16 pontos, diagnósticos por etapa. HUB e camada de desenho permanecem visíveis; máscara das regiões desenhadas é usada na análise. Objetos fisicamente cobertos não podem ser recuperados com certeza. Transição de opacidade de 100ms para novas rotas. Última rota preservada com indicação de dado anterior, sem garantia de validade após movimento. Meta de latência não medida em dispositivo.

## 1.4.2 — rollback controlado, etapa 1
Baseline de visão e captura do commit b9b84e1327136dcec739f6fe70a764d4a6951f30, com as diferenças explícitas: visão síncrona na thread de ImageReader, cache de mesa desativado e tracker da 1.4.1 preservado. Restabelece resolução 960px, amostragem original, detector circular original, intervalo de captura e ocultação de sobreposição do baseline. O classificador bruto não muda; anexamos evidência de neutralidade e brilho ao tracker. Nenhuma migração de preferências, otimização adicional ou nova renderização nesta etapa. Gate de aceitação no dispositivo: mesa completa com 16 bolas visíveis, 3 análises válidas consecutivas em 960x432, 16 observações brutas e branca confirmada, sem timeout ou erro. Não avançar até validação. A ocultação breve e o flicker anterior podem retornar temporariamente.

## 1.4.3 — alvo sob a mira
Captura e cache preservados da 1.4.2. Seleção por linha visual em Kotlin, interseção analítica e geometria de caçapas, avisos de obstáculos e alternativas geométricas. A estimativa para a caçapa não é a trajetória garantida da mira atual. O tempo de blockers inclui ranking de caçapas. Classificação opcional por anéis e histórico 6/10 no commit 6edfd1550e20f7808e4cfdcd2776dbce82e360ab, reversível independentemente. Sem mudanças no layout ou nas preferências do HUB, auto-calibração ou otimização geral. O modo rank não existe nesta variante. Validação em dispositivo pendente.
