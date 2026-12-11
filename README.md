# Pool Aim Pro

Simulador independente de bilhar para Android 8.0+ (API 26). Kotlin e Jetpack Compose, sem acesso à internet ou a outros aplicativos.

## Recursos
- Mira estendida e previsão de trajetórias com colisões, tabelas e caçapas.
- Auto Aim: busca tacadas diretas com geometria ghost ball, verifica obstáculos e simula forças candidatas.
- Ângulo, força e efeito lateral ajustáveis. O efeito é aproximado e atua nos ricochetes.
- Toque para mirar, arraste bolas para reposicioná-las e toque em Tacar para simular.
- Reinicie a mesa para repetir o treino.

Não reproduz integralmente a física de outros jogos. Não é overlay, mod ou integração com o 8 Ball Pool. Não implementa regras completas de partidas.

## Instalação
1. Abra a aba Actions do repositório e selecione uma execução bem-sucedida de Android CI.
2. Baixe o artefato Pool-Aim-Trainer-debug-apk (ZIP), extraia app-debug.apk e instale no Android.
3. O APK é de desenvolvimento, assinado com chave debug; não é uma publicação na Play Store.

## Desenvolvimento
JDK 17, Gradle 8.9, Android SDK 35. Abra no Android Studio ou execute:
```sh
gradle testDebugUnitTest assembleDebug
```

## Testes
Testes JVM para colisão, ricochete, caçapa, busca de tacada e reposicionamento. A compilação automatizada executa os testes antes de disponibilizar o APK.
