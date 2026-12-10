<h1 align="center">Launcher Stars Pixelmon (Android)</h1>

<p align="center">
  <img src="./app_mojo/src/stars/res/drawable-nodpi/stars_logo.png" width="320" alt="Logo do Stars Pixelmon">
</p>

O launcher Android do servidor de Minecraft **Stars Pixelmon**. Instale, entre na sua conta e toque em **JOGAR**: o launcher baixa o jogo, o NeoForge e o modpack do Stars, e entra no servidor.

Ele é feito a partir do [MojoLauncher](https://github.com/MojoLauncher/MojoLauncher), que por sua vez é baseado no [PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher). Todo o mérito de rodar o Minecraft: Java Edition no Android é deles.

## Navegação
- [Recursos](#recursos)
- [Download](#download)
- [Compilar](#compilar)
- [Publicar uma versão](#publicar-uma-versão)
- [Atualizações do Mojo](#atualizações-do-mojo)
- [Licença](#licença)
- [Créditos e componentes de terceiros](#créditos-e-componentes-de-terceiros-e-suas-licenças)

## Recursos
- Tela inicial do Stars: notícias, jogadores online, redes sociais e música, vindos do site do Stars.
- Um toque para jogar: instala e atualiza o modpack do Stars (NeoForge, mods, configurações padrão) e entra no servidor.
- Contas originais (Microsoft) e piratas, com um aviso quando um nome pirata pertence a uma conta original.
- Controles de toque feitos para o Pixelmon e para o mapa, com ícones.
- Atualizações do launcher pelo GitHub Releases: o próprio app oferece as versões novas.
- Português do Brasil por padrão.

## Download
Baixe o APK na [página de versões](https://github.com/GuikiPT/StarsLauncher-Android/releases/latest) e instale. As próximas versões são oferecidas pelo próprio launcher.

## Compilar
Todo o código do Stars fica em `app_mojo/src/stars` (o product flavor `stars`) e em `app_mojo/stars.gradle`.

```bash
./gradlew :app_mojo:assembleFullStarsDebug
```

O APK fica em `app_mojo/build/outputs/apk/fullStars/debug/`. O app de debug (`br.com.starspixelmon.launcher.debug`) é instalado ao lado do app normal.

No Windows, use `.\gradlew.bat` e confira se `mojoexec`, `sdl` e `glfw` têm links simbólicos em `app_mojo/src/main/jni/`.

## Publicar uma versão
Crie e envie uma tag de versão a partir da `main`:

```bash
git tag -a v1.2.3 -m "Stars Pixelmon 1.2.3" && git push origin v1.2.3
```

O workflow **Stars release** compila o APK, assina com a chave de release do Stars e publica como uma GitHub Release. Os launchers instalados oferecem então a atualização. O workflow precisa dos secrets `STARS_KEYSTORE_BASE64` e `STARS_KEYSTORE_PASSWORD` no repositório; toda versão tem que ser assinada com a mesma chave.

## Atualizações do Mojo
A branch `sync` acompanha as versões do MojoLauncher (workflow **Sync Mojo**) e entra na `dev` por um pull request. O [FORK_CHANGES.md](./FORK_CHANGES.md) lista os poucos arquivos do Mojo que o Stars altera e o que rodar depois de um merge.

## Licença
Assim como o MojoLauncher, este launcher usa a licença [GNU LGPLv3](./LICENSE).

O Stars Pixelmon não tem ligação com a Mojang, a Microsoft, a equipe do Pixelmon nem a equipe do MojoLauncher.

## Créditos e componentes de terceiros, e suas licenças
- [MojoLauncher](https://github.com/MojoLauncher/MojoLauncher): [Licença GNU LGPLv3](https://github.com/MojoLauncher/MojoLauncher/blob/v3_openjdk/LICENSE)
- [PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher): [Licença GNU LGPLv3](https://github.com/PojavLauncherTeam/PojavLauncher/blob/v3_openjdk/LICENSE)
- Bibliotecas de suporte do Android: [Licença Apache 2.0](https://android.googlesource.com/platform/prebuilts/maven_repo/android/+/master/NOTICE.txt).
- [Material Symbols / Material Icons](https://github.com/google/material-design-icons) (ícones dos controles de toque): [Licença Apache 2.0](https://github.com/google/material-design-icons/blob/master/LICENSE).
- [SnakeYAML](https://bitbucket.org/snakeyaml/snakeyaml) (lê as configurações do site do Stars): [Licença Apache 2.0](https://bitbucket.org/snakeyaml/snakeyaml/src/master/LICENSE.txt).
- [Holy GL4ES](https://github.com/artdeell/gl4es_extra_extra/): [Licença MIT](https://github.com/ptitSeb/gl4es/blob/master/LICENSE).
- [OpenJDK](https://github.com/PojavLauncherTeam/openjdk-multiarch-jdk8u): [Licença GNU GPLv2](https://openjdk.java.net/legal/gplv2+ce.html).
- [GLFW](https://github.com/MojoLauncher/glfw): [licença zlib](https://github.com/MojoLauncher/glfw/blob/glfw34/LICENSE.md)
- [SDL](https://github.com/MojoLauncher/MojoSDL): [licença zlib](https://github.com/MojoLauncher/MojoSDL/blob/main/LICENSE.txt)
- [LWJGL2-GLFW](https://github.com/MojoLauncher/lwjgl2-glfw): licença BSD de 3 cláusulas
- [LWJGL3](https://github.com/LWJGL/lwjgl3): [Licença BSD-3](https://github.com/LWJGL/lwjgl3/blob/master/LICENSE.md).
- [mojoexec](https://github.com/MojoLauncher/mojoexec): [Licença MIT](https://github.com/MojoLauncher/mojoexec/blob/master/LICENSE)
- [Mesa 3D Graphics Library](https://gitlab.freedesktop.org/mesa/mesa): [Licença MIT](https://docs.mesa3d.org/license.html).
- [pro-grade](https://github.com/pro-grade/pro-grade) (gerenciador de segurança para isolar o Java): [Licença Apache 2.0](https://github.com/pro-grade/pro-grade/blob/master/LICENSE.txt).
- [Authlib-Injector](https://github.com/yushijinhun/authlib-injector) (usado para entrar com contas ely.by): [AGPL-3.0](https://github.com/yushijinhun/authlib-injector/blob/develop/LICENSE).
- [alsoft](https://github.com/kcat/openal-soft/) (biblioteca de saída de áudio): [GNU Library General Public License](https://github.com/kcat/openal-soft/blob/master/COPYING) e [PFFFT modificado](https://github.com/kcat/openal-soft/blob/master/LICENSE-pffft).
- [oboe](https://github.com/google/oboe): [Licença Apache 2.0](https://github.com/google/oboe/blob/main/LICENSE).
- Obrigado ao [Mineskin](https://mineskin.eu/) pelos avatares do Minecraft.
