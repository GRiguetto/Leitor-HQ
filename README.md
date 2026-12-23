# Leitor HQ

Leitor de quadrinhos **`.cbr` e `.cbz`** para **notebook (Windows, Linux, macOS)** e **celular Android**, escrito em Java.
Ele varre o aparelho atrás dos seus quadrinhos, monta uma biblioteca com capas e lembra onde você parou.

![Leitor HQ no modo duas páginas](docs/screenshot-leitor.png)

## Funcionalidades

| Função | Notebook | Android |
|---|---|---|
| Escanear o aparelho atrás de `.cbr` / `.cbz` | Você escolhe as pastas | Varre o armazenamento inteiro e o cartão SD |
| Contagem de páginas | `12 / 40` + barra para pular | `12 / 40` + barra para pular |
| Modo duas páginas | tecla `D` ou botão | botão **Duas págs** |
| Efeito ao virar a página | Deslizar, Desvanecer, Virar página, Nenhum | Deslizar, Desvanecer, Profundidade, Cubo 3D, Nenhum |
| Zoom | de 100% a 500% | pinça (afastar os dedos aproxima, juntar afasta), até 3x–8x configurável |
| Salvar página (marcador) | tecla `B` + menu **Marcadores** | botão **Salvar página** + **Marcadores** |
| Salvar quadrinhos | biblioteca salva + favoritos ★ | biblioteca salva + favoritos ★ |
| Organizar | coleções, busca, filtros e ordenação | coleções, busca, filtros e ordenação |
| Continuar lendo | faixa no topo da biblioteca | faixa no topo da biblioteca |
| Próxima edição | avançar na última página abre a próxima da coleção | avançar na última página abre a próxima da coleção |
| Ler depois | lista própria (filtro e selo) | lista própria (filtro e selo) |
| Renomear / trocar a capa | menu do quadrinho + **Usar como capa** no leitor | menu do quadrinho + botão **Capa** no leitor |
| Backup | exportar/importar + backup automático diário | exportar/importar + backup automático diário |
| Seleção múltipla | Ctrl/Shift + clique, barra de ações | toque longo, ações no menu ⋮ |
| Achar duplicados | botão **Mais** | menu ⋮ |
| Estatísticas de leitura | botão **Mais** | menu ⋮ |
| Arquivo movido ou renomeado | reconhecido ao reescanear (mantém o progresso) | idem |
| Dados do `ComicInfo.xml` (série, número, ano, autor) | ✅ | ✅ |
| Sincronizar o progresso entre aparelhos | por pasta compartilhada | por pasta compartilhada |
| Configurações | janela de **Configurações** (cliques, zoom, qualidade, cache) | tela de **Configurações** (toques, zoom, tela, memória) |
| Lido / não lido | automático na última página, ou manual | automático na última página, ou manual |
| Continuar de onde parou | sim | sim |
| Modo mangá (direita → esquerda) | tecla `M` | botão **Mangá** |
| Abrir direto de um arquivo | **Abrir com** e arrastar e soltar | — |

**Formatos de arquivo:** `.cbz` (ZIP) e `.cbr` (RAR4 e RAR5). O app decide o tipo pelo conteúdo do arquivo, não pela
extensão, então um `.cbr` que na verdade é ZIP também abre.
**Formatos de imagem:** JPG, PNG, GIF, BMP e WebP.

## Requisitos

| | |
|---|---|
| Notebook | **JDK 17 a 21** (recomendado: Temurin 21) |
| Gerar o app | Git e conexão com a internet (o Gradle baixa as bibliotecas na primeira vez) |
| Android | Android 8.0 ou mais novo, e o **Android Studio** para gerar o APK |

> **Atenção:** o Gradle 8.9 usado no projeto **não roda em Java 23 ou mais novo**. Se o seu sistema tem Java 25 como
> padrão, instale o 21 ao lado e use-o só para este projeto (veja abaixo). O sintoma é o erro
> `Unsupported class file major version 69`.

## Baixar pronto (sem compilar)

Cada versão publicada aparece na aba **Releases** do repositório, com o APK do Android e o `.jar` do notebook para
Linux, Windows e macOS. Baixe o arquivo do seu sistema e siga a parte de atalho abaixo (o jar é o mesmo `LeitorHQ.jar`).

**Para publicar uma versão** (quem mantém o projeto):

```bash
git tag v1.3
git push origin v1.3
```

O GitHub Actions roda os testes, gera o APK e os três jars e cria a release sozinho (leva uns 10 minutos).
A cada commit na `main`, os mesmos arquivos também ficam disponíveis na aba **Actions**, em *Artifacts*.

## Instalação no notebook

### 1. Instalar o JDK 21

**Fedora**
```bash
sudo dnf install -y adoptium-temurin-java-repository
sudo dnf install -y temurin-21-jdk
```

**Ubuntu / Debian**
```bash
sudo apt install -y openjdk-21-jdk
```

**Windows** (PowerShell)
```powershell
winget install EclipseAdoptium.Temurin.21.JDK
```

**macOS**
```bash
brew install --cask temurin@21
```

Confira com `java -version`. Se aparecer uma versão diferente de 21 (por exemplo 25), use o 21 só nesta sessão do terminal:

```bash
# Linux (ajuste o caminho se o seu for diferente; veja: ls /usr/lib/jvm)
export JAVA_HOME=/usr/lib/jvm/temurin-21-jdk
export PATH=$JAVA_HOME/bin:$PATH
java -version
```

Ou troque o padrão do sistema (Linux): `sudo alternatives --config java`.

### 2. Baixar e gerar o programa

```bash
git clone https://github.com/GRiguetto/Leitor-HQ.git
cd Leitor-HQ
chmod +x gradlew                    # só Linux/macOS
./gradlew :desktop:shadowJar        # Windows: gradlew.bat :desktop:shadowJar
```

O arquivo gerado é `desktop/build/libs/LeitorHQ.jar`. Para abrir:

```bash
java -jar desktop/build/libs/LeitorHQ.jar
```

> Gere o `.jar` **no mesmo sistema operacional em que vai usar**. O JavaFX embutido no jar é específico do sistema
> (um jar gerado no Windows não abre no Linux).

### 3. Criar um atalho

**Linux (KDE, GNOME e outros)**

```bash
JDK=$(dirname $(dirname $(readlink -f $(which java))))
mkdir -p ~/.local/bin ~/.local/share/applications ~/.local/share/icons
cp desktop/build/libs/LeitorHQ.jar ~/.local/bin/LeitorHQ.jar

cat > ~/.local/share/icons/leitorhq.svg <<'SVG'
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48">
  <rect x="4" y="4" width="40" height="40" rx="7" fill="#E5A00D"/>
  <rect x="10" y="10" width="12" height="28" fill="#1F1F24"/>
  <rect x="26" y="10" width="12" height="13" fill="#1F1F24"/>
  <rect x="26" y="27" width="12" height="11" fill="#FFFFFF"/>
</svg>
SVG

cat > ~/.local/share/applications/leitorhq.desktop <<DESKTOP
[Desktop Entry]
Type=Application
Name=Leitor HQ
Comment=Leitor de quadrinhos CBR/CBZ
Exec=$JDK/bin/java -jar $HOME/.local/bin/LeitorHQ.jar %f
Icon=$HOME/.local/share/icons/leitorhq.svg
Terminal=false
Categories=Graphics;Viewer;
MimeType=application/vnd.comicbook+zip;application/vnd.comicbook-rar;application/x-cbz;application/x-cbr;
DESKTOP

chmod +x ~/.local/share/applications/leitorhq.desktop
update-desktop-database ~/.local/share/applications 2>/dev/null
```

**Abrir `.cbz` e `.cbr` com dois cliques** (Linux): depois de criar o atalho acima, rode

```bash
xdg-mime default leitorhq.desktop application/vnd.comicbook+zip application/vnd.comicbook-rar
```

Ou, no gerenciador de arquivos, clique com o botão direito num quadrinho → **Abrir com** → **Leitor HQ**. O quadrinho entra na biblioteca (se ainda não estava) e abre direto.

Depois procure **Leitor HQ** no menu de aplicativos. Se o `java` do seu terminal for o 25, edite a linha `Exec=` do
arquivo `.desktop` e coloque o caminho completo do Java 21, por exemplo `/usr/lib/jvm/temurin-21-jdk/bin/java`.

**Windows:** crie um arquivo `LeitorHQ.bat` ao lado do jar com:

```bat
@echo off
start "" javaw -jar "%~dp0LeitorHQ.jar" %*
```

Clique com o botão direito no `.bat` → **Enviar para → Área de trabalho (atalho)**. Para abrir quadrinhos com dois cliques: botão direito num `.cbz` → **Abrir com → Escolher outro aplicativo** → escolha o `LeitorHQ.bat`.

**Instalador próprio (opcional):** o `jpackage`, que vem no JDK, gera um instalador nativo:

```bash
jpackage --input desktop/build/libs --main-jar LeitorHQ.jar \
         --main-class hq.desktop.Launcher --name LeitorHQ --type deb
```

Troque `deb` por `rpm` (Fedora), `exe` ou `msi` (Windows, precisa do WiX Toolset) ou `dmg` (macOS).

## Instalação no Android

### 1. Gerar o APK

1. Instale o **Android Studio**: <https://developer.android.com/studio>. Na primeira abertura, deixe o assistente
   baixar o Android SDK.
2. **File → Open** e escolha a pasta `LeitorHQ`. Espere o *Gradle sync* terminar (aceite as licenças se pedir).
3. **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. O arquivo fica em `android/build/outputs/apk/debug/android-debug.apk`.

Pelo terminal (com o Android SDK instalado e a variável `ANDROID_HOME` configurada):

```bash
./gradlew :android:assembleDebug
```

### 2. Instalar no celular

**Opção A, por arquivo:** envie o `android-debug.apk` para o celular (cabo USB, Drive, Telegram…), toque nele e permita
*instalar apps desconhecidos* para o aplicativo que você usou para abri-lo.

**Opção B, por cabo (adb):**

1. No celular: **Configurações → Sobre o telefone**, toque 7 vezes em **Número da versão** e ative
   **Depuração USB** nas *Opções do desenvolvedor*.
2. Conecte o cabo, aceite a permissão no celular e rode:

```bash
adb devices
adb install -r android/build/outputs/apk/debug/android-debug.apk
```

### 3. Primeiro uso no celular

1. Abra o **Leitor HQ** e toque em **Escanear dispositivo** (ou no menu ⋮ → *Escanear dispositivo*).
2. O app pede **acesso a todos os arquivos**. Toque em **Abrir configuração**, ative a chave do Leitor HQ e volte.
   A busca começa sozinha.
3. As capas aparecem conforme os quadrinhos são indexados. Toque em uma capa para ler.

> **Por que "acesso a todos os arquivos"?** É o único jeito de varrer o aparelho sozinho. Por isso o app não é feito
> para a Play Store. Ele **só lê** os seus arquivos: nunca apaga nem altera um quadrinho.

## Como usar

### Biblioteca

**Notebook**

1. Clique em **Adicionar pasta** e escolha onde estão os quadrinhos. Subpastas entram junto.
2. O app conta as páginas e gera as capas em segundo plano (a barra de status mostra o andamento).
3. Clique numa capa para ler.
4. Use **Reescanear** quando adicionar quadrinhos novos nas pastas.
5. **Arrastar e soltar:** solte arquivos `.cbz` / `.cbr` ou pastas na janela para adicionar.
6. **Abrir com:** clique com o botão direito num quadrinho no gerenciador de arquivos e abra com o Leitor HQ (veja *Criar um atalho*).

**Android:** menu ⋮ → **Escanear dispositivo**.

**Organização**

- **Coleção:** vem do nome da pasta onde o quadrinho está. Você pode mudar quando quiser.
- **Continuar lendo:** faixa no topo com os quadrinhos que você começou e não terminou, do mais recente para o mais antigo. Aparece só na visão geral (sem filtro, coleção ou busca).
- **Filtros:** Todos, Não lidos, Lendo, Lidos, Favoritos e Ler depois.
- **Busca:** por título ou nome da coleção.
- **Ordenar por:** Título, Mais recentes ou Última leitura.
- **Tamanho das capas:** no notebook, caixa **Capas** (Pequenas, Médias, Grandes); no Android, **Configurações → Colunas na grade**.
- **Indicadores na capa:** ✓ verde = lido, ★ = favorito, **DEPOIS** = está em “Ler depois”, barra no rodapé = progresso de quem está sendo lido.

**Menu de cada quadrinho** (botão direito no notebook; no Android, toque longo e depois **Mais opções…** no menu ⋮):

- Marcar como lido / não lido
- Adicionar / tirar dos favoritos
- Adicionar / tirar de “Ler depois”
- Renomear
- Mudar coleção
- Marcar a coleção inteira como lida (no notebook também como não lida)
- Remover da biblioteca (**não apaga o arquivo**)

**Seleção múltipla**

- **Notebook:** **Ctrl + clique** marca ou desmarca um quadrinho; **Shift + clique** marca do último clicado até aquele. Depois de marcar o primeiro, um simples clique nos outros marca também. Uma barra aparece no topo com **Marcar lidos**, **Marcar não lidos**, **Favoritar**, **Ler depois**, **Coleção…**, **Remover**, **Selecionar tudo** e **Limpar seleção** (ou tecla `Esc`).
- **Android:** **toque longo** num quadrinho começa a seleção; depois toque nos outros para marcar ou desmarcar. O menu ⋮ mostra as ações (lidos, não lidos, favoritos, ler depois, coleção, remover, selecionar tudo). O botão **voltar** sai da seleção.
- “Remover” tira da biblioteca; os arquivos continuam no aparelho.

**ComicInfo.xml (série e número)**

Muitos quadrinhos trazem dentro do arquivo um `ComicInfo.xml` com série, número, ano e autor. Ao indexar, o app lê esse arquivo e:

- guarda série, número, ano e autor (no notebook aparecem na dica que surge ao parar o mouse sobre a capa);
- se **Usar o ComicInfo.xml** estiver ligado (padrão), usa série e número como título (`Batman 07`) e a série como coleção, para as edições ficarem juntas e em ordem;
- **nunca troca** um título ou uma coleção que você mesmo mudou.

Quadrinhos que já estavam na biblioteca também são lidos uma vez, em segundo plano. Para reaplicar sem reabrir os arquivos (por exemplo, depois de ligar a opção), use **Mais → Organizar pelo ComicInfo.xml** no notebook ou o item de mesmo nome no menu ⋮ do Android.

**Sincronizar o progresso entre notebook e celular**

O app não precisa de servidor: ele troca um pequeno arquivo `leitor-hq-<aparelho>.json` por uma **pasta compartilhada** que outro programa mantém igual nos dois aparelhos (Syncthing, Google Drive, Nextcloud…).

1. Crie a pasta e sincronize-a entre os aparelhos com o programa que você usa. Exemplo com Syncthing: `~/Sync/LeitorHQ` no notebook e `/storage/emulated/0/Sync/LeitorHQ` no celular.
2. **Notebook:** Configurações → Biblioteca → **Pasta de sincronização** → Escolher…
3. **Android:** Configurações → Biblioteca → **Pasta de sincronização** → digite o caminho.
4. Pronto. O app sincroniza ao abrir, ao voltar da leitura (no máximo uma vez por minuto no Android) e quando você pede em **Sincronizar agora**.

Como funciona: cada aparelho grava o seu arquivo e lê os dos outros. O progresso mais recente vence; marcadores, favoritos, “ler depois” e “lido” são somados. Os quadrinhos são reconhecidos pelo **título e número de páginas** (os caminhos são diferentes em cada aparelho), então use o mesmo título nos dois, e o quadrinho precisa existir nos dois aparelhos. Limites: desfazer algo (tirar dos favoritos, marcar como não lido) não é espalhado para o outro aparelho, e o tempo de leitura mostrado fica com o maior dos aparelhos, não a soma.

**Duplicados, estatísticas e arquivos movidos**

- **Achar duplicados:** botão **Mais** (notebook) ou menu ⋮ (Android). Lista os arquivos com o mesmo tamanho e o mesmo número de páginas e oferece **Remover as cópias extras**. Fica a cópia lida mais recentemente, o progresso e os favoritos das outras são juntados a ela, e nenhum arquivo é apagado.
- **Estatísticas de leitura:** quadrinhos lidos, lendo e não lidos, páginas lidas, tempo de leitura (soma o tempo em que o leitor fica aberto, no máximo 3 horas por vez) e as coleções com mais quadrinhos lidos.
- **Arquivo movido ou renomeado:** ao **Reescanear**, o app reconhece o quadrinho pelo tamanho do arquivo e leva o progresso, os marcadores e os favoritos para o novo caminho. Se houver mais de um arquivo igual e o app não puder ter certeza, ele não junta nada (você não perde nem mistura progresso).

**Backup da biblioteca**

- **Notebook:** botão **Mais** na barra de cima → **Exportar biblioteca…** ou **Importar biblioteca…**.
- **Android:** menu ⋮ → **Exportar biblioteca** (salva em `Download/LeitorHQ-backup.json`) e **Importar biblioteca** (lê o mesmo arquivo).
- **Automático:** uma cópia por dia (as 7 mais recentes) na pasta `backups/` ao lado do `library.json`.
- Ao importar, o app casa os quadrinhos pelo caminho do arquivo e, se não achar, por **título + número de páginas**. Fica com o progresso mais recente e junta marcadores e favoritos. Assim dá para levar o progresso de um aparelho para o outro (copie o arquivo de backup entre eles).

**Lido, lendo, não lido:** o quadrinho vira **Lido** sozinho quando você chega na última página. Vira **Lendo**
quando você passa da primeira. Dá para mudar na mão a qualquer momento. Ao reabrir um quadrinho lido, ele começa do início.

### Lendo no notebook

| Ação | Como |
|---|---|
| Próxima / anterior | `→` `←`, `Espaço` / `Backspace`, `PageDown` / `PageUp`, clique no terço direito / esquerdo da tela, roda do mouse (com zoom 100%) |
| Primeira / última página | `Home` / `End` |
| Pular para uma página | arrastar a barra de baixo |
| Zoom | `+` `-`, `Ctrl` + roda, gesto de pinça no touchpad, botões **−** **+** |
| Voltar ao tamanho da tela | tecla `0` ou botão **Ajustar** |
| Ajustar pela largura | botão **Largura** |
| Mover a página com zoom | arrastar com o mouse |
| Modo duas páginas | `D` ou botão **Duas páginas** |
| Modo mangá | `M` ou botão **Mangá** |
| Salvar / remover marcador | `B` ou botão **Salvar página** |
| Usar a página atual como capa | botão **Usar como capa** |
| Ir para um marcador | menu **Marcadores** |
| Efeito ao virar | caixa **Efeito** na barra de cima |
| Tela cheia | `F` ou `F11` |
| Abrir as configurações | botão **Config.** na barra de cima (ou **Configurações** na biblioteca) |
| Voltar para a biblioteca | `Esc` ou **◀ Biblioteca** |

### Lendo no Android

A página vira **só com um toque** nas laterais da tela. Deslizar o dedo não vira a página, assim dá para
mover a página com zoom sem querer passar para a próxima.

| Ação | Como |
|---|---|
| Próxima página | tocar **uma vez** na lateral **direita** |
| Página anterior | tocar **uma vez** na lateral **esquerda** |
| Abrir/fechar o menu (barras de cima e de baixo) | tocar no **centro** da tela |
| Zoom | **pinça**: afastar os dedos aproxima, juntar os dedos afasta |
| Mover a página com zoom | arrastar com um dedo |
| Virar com o volume | **volume −** = próxima, **volume +** = anterior |
| Pular para uma página | arrastar a barra de baixo |
| Duas páginas / Mangá / Efeito | botões na barra de baixo |
| Salvar página | botão **Salvar página** (ou toque longo, se configurado) |
| Ir para um marcador | botão **Marcadores** |
| Girar a página | botão **Girar** (90° a cada toque, só nesta leitura) |
| Usar a página atual como capa | botão **Capa** |
| Abrir as configurações | botão **Config.** na barra de baixo, ou menu ⋮ da biblioteca → **Configurações** |

No modo mangá, os lados se invertem: a lateral direita volta e a esquerda avança.

### Configurações (Android)

Tudo é salvo na hora. Para abrir: menu ⋮ da biblioteca → **Configurações**, ou o botão **Config.** dentro do leitor.

| Seção | Opção | O que faz |
|---|---|---|
| Biblioteca | Colunas na grade de capas | Automático, 2, 3, 4 ou 5 colunas. |
| | Usar o ComicInfo.xml | Liga/desliga o uso de série e número como título e coleção. |
| | Pasta de sincronização | Caminho da pasta compartilhada com o notebook (ou desativada). |
| Virar páginas | Virar deslizando o dedo | Desligado por padrão. Ligado, deslizar também vira a página (pode atrapalhar o zoom). |
| | Largura das zonas de toque | Estreita 25%, Média 33% ou Larga 45% de cada lado. |
| | Inverter os lados do toque | Direita volta, esquerda avança. |
| | Virar com toque mesmo com zoom | Desligado: com zoom, as laterais não viram a página. |
| | Botões de volume viram a página | Liga/desliga. |
| | Toque longo na página | Nada, salvar a página ou abrir/fechar o menu. |
| | Vibração leve ao virar | Usa a vibração de toque do aparelho. |
| Zoom | Toque duplo dá zoom | Desligado por padrão, para o toque nas laterais responder na hora. |
| | Zoom máximo | 3x, 4x, 6x ou 8x. |
| Leitura | Efeito ao virar página | Deslizar, Desvanecer, Profundidade, Cubo 3D ou Nenhum. |
| | Duas páginas / Capa sozinha / Modo mangá | Valores iniciais da leitura. |
| | Duas páginas automático ao deitar | Em paisagem liga o modo duas páginas e em pé desliga. |
| | Ao avançar na última página | Abrir a próxima edição automaticamente, perguntar antes ou não abrir. |
| | Pular as edições já lidas | Ao abrir a próxima, passa direto pelas já lidas. |
| Tela | Manter a tela ligada | Evita apagar enquanto lê. |
| | Esconder as barras do sistema | Tela cheia ao ler. |
| | Orientação | Automática, sempre em pé ou sempre deitado. |
| | Brilho no leitor | Do sistema, ou 10%, 25%, 50%, 75%, 100% (vale só dentro do leitor). |
| | Tom da página | Normal, sépia, cinza ou luz amarelada (menos azul). |
| Memória e qualidade | Qualidade das páginas | Economia, Normal ou Alta. Se o app fechar sozinho em quadrinhos pesados, use Economia. |
| | Tamanho máximo do cache | 256 MB, 512 MB, 1 GB (padrão), 2 GB ou sem limite. Os quadrinhos lidos há mais tempo saem primeiro. |
| Manutenção | Limpar o cache de páginas | Libera espaço (não apaga os quadrinhos). |
| | Restaurar configurações padrão | Volta tudo ao original (biblioteca e marcadores não mudam). |

### Detalhes dos modos

- **Duas páginas:** a capa fica sozinha, como numa revista impressa. As demais viram pares (2-3, 4-5…). Páginas
  largas (mais largas que altas, as páginas duplas) ficam sozinhas na tela.
- **Mangá:** inverte a direção. A próxima página fica à esquerda, e no modo duas páginas a primeira página do par fica à direita.
- **Próxima edição:** na última página, o app avisa qual é a próxima edição da coleção. Ao avançar mais uma vez (seta, clique ou toque na lateral, roda do mouse, botão de volume), ela abre sozinha e o quadrinho que você terminou fica marcado como lido. A próxima é a que vem depois na ordem da biblioteca, dentro da mesma coleção (Batman 2 vem antes de Batman 10). Em **Configurações → Ao avançar na última página** você escolhe entre *Abrir automaticamente*, *Perguntar antes* ou *Não abrir*, e pode ligar *Pular as edições já lidas*. No último quadrinho da coleção aparece "Fim da coleção".
- **Marcadores:** são salvos por quadrinho. No modo duas páginas, salvar marca a primeira página do par.

### Configurações (notebook)

Botão **Configurações** na biblioteca ou **Config.** dentro do leitor. Tudo é salvo na hora.

| Seção | Opção | O que faz |
|---|---|---|
| Virar páginas | Roda do mouse vira a página | Liga/desliga (com o zoom em 100%). |
| | Clique nas laterais vira a página | Liga/desliga (com o zoom em 100%). |
| | Largura das zonas de clique | Estreita 25%, Média 33% ou Larga 45% de cada lado. |
| Zoom | Zoom máximo | 3x, 4x, 5x (padrão) ou 8x. |
| Biblioteca | Usar o ComicInfo.xml | Liga/desliga o uso de série e número como título e coleção. |
| | Pasta de sincronização | Escolher… / Desativar. |
| Leitura | Capa sozinha no modo duas páginas | Liga/desliga. |
| | Ao avançar na última página | Abrir a próxima edição automaticamente, perguntar antes ou não abrir. |
| | Pular as edições já lidas | Ao abrir a próxima, passa direto pelas já lidas. |
| | Esconder as barras em tela cheia | Liga/desliga. |
| Memória e qualidade | Qualidade das páginas | Economia, Normal ou Alta (vale para as próximas páginas). |
| | Tamanho máximo do cache | 256 MB, 512 MB, 1 GB (padrão), 2 GB ou sem limite. |
| Manutenção | Limpar o cache / Restaurar padrões | Libera espaço; volta tudo ao original. |

Duas páginas, modo mangá e efeito ao virar ficam na barra do leitor.

## Onde ficam os dados

| | |
|---|---|
| Notebook | pasta `~/.leitor-hq` (no Windows: `C:\Users\SEU_USUARIO\.leitor-hq`) |
| Android | armazenamento interno do app |

Dentro: `library.json` (biblioteca, progresso, marcadores, favoritos), `covers/` (capas), `backups/` (cópias automáticas
diárias) e `cache/` (páginas descompactadas dos quadrinhos abertos, para reabrir na hora; o limite é 1 GB e o
Android permite mudar nas configurações).

Para fazer backup da biblioteca no notebook, copie o `library.json`.

> O progresso é ligado ao **caminho do arquivo**. Se você mover ou renomear um quadrinho, use **Reescanear**: o app
> reconhece o arquivo pelo tamanho e leva o progresso junto (veja *Arquivo movido ou renomeado*). Se o arquivo mudar
> de conteúdo (por exemplo, for recompactado), ele passa a ser um quadrinho novo.

## Solução de problemas

| Problema | Solução |
|---|---|
| `Unsupported class file major version 69` (ou 68, 67…) | O Gradle está rodando em um Java novo demais. Use o JDK 21 (veja *Instalar o JDK 21*) e rode `./gradlew --stop` antes de tentar de novo. |
| Timeout ao baixar o Gradle ou as bibliotecas | Rede lenta. Rode o comando de novo (o Gradle retoma). Para aumentar o tempo limite, crie `~/.gradle/gradle.properties` com `systemProp.org.gradle.internal.http.connectionTimeout=120000` e `systemProp.org.gradle.internal.http.socketTimeout=120000`. |
| Não baixa `junrar:8.1.2` | Em `core/build.gradle`, troque por `7.5.5`. Essa versão só lê RAR4. |
| `SDK location not found` ao gerar o APK pelo terminal | Crie `local.properties` na raiz com `sdk.dir=/caminho/do/Android/Sdk`, ou gere o APK pelo Android Studio. |
| Quadrinho com ⚠ **ilegível** | Arquivo corrompido, com senha ou RAR em vários volumes. Converta para `.cbz`. |
| Uma página não abre no notebook | Formato raro de imagem (AVIF, JXL…). O app aceita JPG, PNG, GIF, BMP e WebP. |
| A primeira abertura de um quadrinho demora | O app descompacta o quadrinho para o cache. As próximas aberturas são imediatas. |
| O atalho do menu não abre | Rode o comando da linha `Exec=` direto no terminal para ver o erro. |

## Testes

O núcleo tem testes automatizados (JUnit 5). Para rodar:

```bash
./gradlew :core:test
```

O GitHub Actions roda os testes antes de gerar o APK: se algum falhar, o build para.

## Estrutura do projeto

```
LeitorHQ/
├── core/      Java puro: lê CBR/CBZ, biblioteca (JSON), progresso, cache, modo duas páginas
├── desktop/   JavaFX (notebook): biblioteca em grade + leitor
└── android/   App Android: ViewPager2 (virar página) + PhotoView (zoom)
```

O `core` concentra toda a lógica, e as duas telas só a chamam. Assim, notebook e celular leem os arquivos do mesmo jeito.

**Como funciona por baixo**

- O quadrinho é descompactado uma vez para uma pasta de cache, com as páginas numeradas em ordem natural (a página 2 vem antes da 10).
  Só a página que está na tela vira imagem na memória, e as vizinhas são pré-carregadas.
- O formato (ZIP ou RAR) é detectado pelos primeiros bytes do arquivo.
- A biblioteca é um único `library.json`, gravado de forma segura (arquivo temporário e troca).

## Limitações

- Não lê `.cb7`, `.cbt`, PDF nem EPUB.
- RAR protegido por senha ou em vários volumes não abre.
- Não há sincronização de progresso entre notebook e celular (cada um tem a sua biblioteca).
- No Android o app usa acesso a todos os arquivos, por isso não é indicado para a Play Store.
- Os atalhos de teclado do notebook são fixos (ainda não dá para remapear).

Veja a lista de melhorias previstas em [Melhorias planejadas](#melhorias-planejadas).

## Melhorias planejadas

Lista de ideias para as próximas versões. Marque com `[x]` quando uma for concluída.
Dificuldade: 🟢 fácil · 🟡 média · 🔴 trabalhosa.

### Primeiras da fila

Maior ganho no dia a dia com menos esforço:

- [x] 🟢 **Seção "Continuar lendo"** no topo da biblioteca, com os últimos quadrinhos abertos
- [x] 🟡 **Abrir a próxima edição** automaticamente ao terminar um quadrinho da mesma coleção
- [x] 🟡 **Seleção múltipla** na biblioteca (marcar vários como lidos, mudar a coleção de vários, remover vários)
- [x] 🟡 **Abrir arquivo direto pelo gerenciador de arquivos** no notebook (`Abrir com → Leitor HQ`)
- [ ] 🟡 **Abrir arquivo direto pelo gerenciador de arquivos** no Android, sem precisar escanear
- [ ] 🟡 **Escolher pastas específicas no Android**, em vez de acesso a todos os arquivos
- [x] 🟡 **Tela de configurações no notebook**, com as mesmas opções do Android

### Leitura

- [ ] 🟡 **Rolagem contínua** na vertical (para webtoons e quadrinhos longos)
- [ ] 🟡 **Manter o zoom ao virar a página**, com opção nas configurações
- [ ] 🟡 **Leitura guiada por quadros** (a tela passa de requadro em requadro)
- [x] 🟢 **Girar a página** manualmente (Android)
- [ ] 🟡 **Cortar margens** automaticamente para a página ocupar mais a tela
- [x] 🟢 **Brilho, filtro de luz azul e tom sépia ou cinza** dentro do leitor (Android)
- [x] 🟡 **Modo duas páginas automático** quando o celular está deitado (Android)
- [ ] 🟡 **Ajustar a velocidade do efeito** de virar página
- [x] 🟢 **Vibração leve ao virar** (Android)
- [ ] 🔴 **Efeito de folha realmente virando** (page curl)
- [x] 🟢 **Gestos configuráveis**: toque longo para salvar a página ou abrir o menu (Android)
- [ ] 🟡 **Miniaturas de todas as páginas** numa grade, para pular para uma página vendo a imagem

### Biblioteca e organização

- [x] 🟡 **Ler o `ComicInfo.xml`** dos arquivos (série, número, ano, autor) e usar para organizar (a sinopse ainda não)
- [x] 🟡 **Agrupar por série** e ordenar por número da edição (a série vira a coleção e o número entra no título)
- [x] 🟢 **Renomear o título** e **trocar a capa** (usando a página que está na tela como capa)
- [ ] 🟡 **Tags** personalizadas e **nota por estrelas**
- [x] 🟢 **Lista "Ler depois"**
- [ ] 🟡 **Notas nos marcadores** (dar nome ou escrever um comentário numa página salva)
- [x] 🟡 **Detectar quadrinhos duplicados** (mesmo tamanho e mesmo número de páginas)
- [x] 🟡 **Reconhecer arquivos movidos ou renomeados** sem perder o progresso (pelo tamanho do arquivo, ao reescanear)
- [ ] 🟡 **Escaneamento automático** ao abrir o app e, no notebook, ao detectar arquivo novo na pasta
- [x] 🟡 **Estatísticas de leitura** (páginas lidas, quadrinhos concluídos, tempo de leitura)
- [ ] 🟡 **Biblioteca oculta** protegida por PIN ou biometria

### Formatos e arquivos

- [ ] 🟡 **Suporte a `.cb7` e `.cbt`**, além de `.cbz` e `.cbr`
- [ ] 🔴 **Suporte a PDF** (e depois EPUB de quadrinhos)
- [ ] 🟡 **RAR protegido por senha** (pedir a senha ao abrir)
- [ ] 🔴 **RAR em vários volumes**
- [ ] 🟡 **Converter CBR para CBZ** dentro do app
- [ ] 🟢 **Suporte a mais formatos de imagem** (AVIF, JPEG XL) onde o sistema permitir

### Sincronização e backup

- [x] 🟢 **Exportar e importar a biblioteca** (progresso, marcadores, favoritos) em um arquivo
- [x] 🟡 **Sincronizar o progresso entre notebook e celular** por pasta compartilhada (Syncthing, Drive, Nextcloud)
- [x] 🟢 **Backup automático** do `library.json`

### Aparência

- [ ] 🟡 **Tema claro e tema escuro** com cor de destaque à escolha
- [ ] 🟡 **Visual novo no Android** com Material 3 e ícone adaptativo
- [ ] 🟡 **Traduções** (inglês, espanhol) com os textos separados do código
- [x] 🟢 **Tamanho das capas** ajustável na biblioteca (grade menor ou maior)

### Notebook

- [x] 🟢 **Lembrar o tamanho e a posição da janela**
- [x] 🟡 **Arrastar e soltar** arquivos ou pastas na janela para adicionar
- [x] 🟡 **Associar `.cbz` e `.cbr`** ao app (abrir com dois cliques; Linux e Windows)
- [ ] 🟡 **Atalhos de teclado configuráveis**
- [ ] 🟡 **Instaladores prontos** (`.deb`, `.rpm`, `.msi`, `.dmg`) gerados automaticamente

### Android

- [ ] 🟡 **Widget "Continuar lendo"** na tela inicial
- [ ] 🟡 **Layout próprio para tablets** e telas dobráveis
- [ ] 🟡 **Compatibilidade com TalkBack** e outros recursos de acessibilidade
- [x] 🟢 **Limite de tamanho do cache** configurável (Android; no notebook o limite fixo é 1 GB)
- [ ] 🟡 **Pré-carregar mais páginas** com economia de memória

### Qualidade e projeto

- [x] 🟢 **Testes automatizados** do núcleo (`NaturalOrder`, `Spreads`, `Library`, leitura de CBZ, cache)
- [x] 🟡 **Publicar o APK em Releases** automaticamente ao criar uma tag de versão (junto com os jars do notebook)
- [x] 🟡 **Gerar o `.jar` do notebook** para Linux, Windows e macOS pelo GitHub Actions
- [x] 🟢 **Atualizar as versões das ações** do workflow (checkout, setup-java e upload-artifact na v6)
- [ ] 🟡 **Migrar a biblioteca para SQLite** se ela passar de alguns milhares de quadrinhos
- [ ] 🟡 **Tela de relatório de erros**, para copiar a mensagem quando um quadrinho não abrir
- [ ] 🟢 **Escolher uma licença** e adicionar o arquivo `LICENSE`

Teve uma ideia? Abra uma *issue* no repositório com a sugestão.

## Tecnologias

[JavaFX](https://openjfx.io) · [junrar](https://github.com/junrar/junrar) · [Gson](https://github.com/google/gson) ·
[TwelveMonkeys ImageIO](https://github.com/haraldk/TwelveMonkeys) (WebP e JPEG CMYK no notebook) ·
[PhotoView](https://github.com/Baseflow/PhotoView) · AndroidX (AppCompat, RecyclerView, ViewPager2)
