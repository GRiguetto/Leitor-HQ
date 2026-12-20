# Leitor HQ — notebook (Windows/Linux/Mac) + celular Android

Lê `.cbz` e `.cbr` (RAR4 e RAR5). Mesmo núcleo em Java nos dois.

## O que ele faz

| Função | Notebook | Android |
|---|---|---|
| Escanear o aparelho atrás de .cbr/.cbz | Escolhe pastas | Varre o armazenamento todo (e cartão SD) |
| Contagem de páginas | `12 / 40` + barra | `12 / 40` + barra |
| Modo duas páginas | `D` ou botão | botão "Duas págs" |
| Efeito ao virar página | Deslizar, Desvanecer, Virar, Nenhum | Deslizar, Desvanecer, Profundidade, Cubo 3D, Nenhum |
| Zoom | `+` `-` `0`, Ctrl+roda, pinça, botões "Ajustar"/"Largura" | pinça e toque duplo |
| Salvar página (marcador) | `B` + menu "Marcadores" | botão "Salvar página" + "Marcadores" |
| Salvar quadrinhos | Biblioteca salva + ★ favoritos | idem |
| Organizar | Coleções (pasta de origem, editável), busca, ordenação | idem |
| Lido / não lido | Automático na última página; manual no botão direito | Automático; manual no toque longo |
| Continua de onde parou | sim | sim |
| Modo mangá (direita → esquerda) | `M` | botão "Mangá" |

Atalhos no notebook: setas / PageUp / PageDown / Espaço (virar), Home/End, `F` tela cheia, `Esc` volta.
No Android: toque nas laterais vira a página, toque no centro abre o menu, botões de volume viram a página.

## 1. Instalar o que precisa (uma vez)

1. **JDK 17 ou mais novo** — https://adoptium.net (Temurin). Marque a opção de colocar no PATH.
   Teste no terminal: `java -version`.
2. **Android Studio** — https://developer.android.com/studio (já traz o Android SDK).

## 2. Notebook

Abra um terminal dentro da pasta `LeitorHQ`:

```
./gradlew :desktop:shadowJar        (Windows: gradlew.bat :desktop:shadowJar)
java -jar desktop/build/libs/LeitorHQ.jar
```

Na primeira vez o Gradle baixa as dependências (alguns minutos). O `LeitorHQ.jar` gerado é o programa.
Crie um atalho (ou um `.bat` com `java -jar caminho\LeitorHQ.jar`) para abrir com dois cliques.

Importante: gere o jar **no mesmo sistema onde vai usar** (Windows gera para Windows etc.).

Dentro do app: **Adicionar pasta** → escolha onde estão os quadrinhos → ele indexa e gera as capas.
Clique na capa para ler. Botão direito: lido/não lido, favorito, coleção, remover.
Os dados ficam em `~/.leitor-hq`.

Instalador de verdade (opcional, JDK 17+): 
```
jpackage --input desktop/build/libs --main-jar LeitorHQ.jar --main-class hq.desktop.Launcher --name LeitorHQ --type exe
```
(`--type exe` precisa do WiX no Windows; no Linux use `deb`, no Mac `dmg`.)

## 3. Celular Android

### Gerar o APK
1. Abra o Android Studio → **Open** → escolha a pasta `LeitorHQ`. Espere o "Gradle sync" terminar
   (ele baixa o SDK e as bibliotecas sozinho; aceite as licenças se pedir).
2. Menu **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
3. Quando terminar, clique em **locate**. O arquivo é `android/build/outputs/apk/debug/android-debug.apk`.

(Pelo terminal: `./gradlew :android:assembleDebug`, com o Android SDK instalado.)

### Instalar no celular
**Jeito A — arquivo:** passe o `android-debug.apk` para o celular (cabo USB, Drive, WhatsApp…), toque nele
e permita "instalar apps desconhecidos" para o app que você usou para abrir.

**Jeito B — direto do Android Studio:** no celular ative *Opções do desenvolvedor → Depuração USB*
(toque 7 vezes em "Número da versão" para liberar), ligue o cabo, escolha o aparelho na barra do
Android Studio e clique em ▶ Run.

### Primeiro uso
1. Abra **Leitor HQ** → toque em "Escanear dispositivo" (ou menu ⋮ → Escanear dispositivo).
2. Ele pede **acesso a todos os arquivos**: toque em "Abrir configuração" e ative a chave do Leitor HQ.
   Volte ao app — a busca começa sozinha.
3. As capas aparecem conforme ele indexa. Toque numa capa para ler.

Por que acesso a todos os arquivos? É o único jeito de varrer o aparelho sozinho (o app não é para a
Play Store). Ele só lê; nunca apaga nem altera seus quadrinhos.

## Problemas comuns

- **Falha ao baixar `junrar:8.1.2`**: em `core/build.gradle` troque por `7.5.5` (lê só RAR4).
- **"Unsupported class file major version"**: o Gradle está usando JDK antigo. Use JDK 17+.
- **CBR ilegível / ⚠**: arquivo corrompido, protegido por senha ou RAR multivolume. Converta para CBZ.
- **Imagem que não abre no notebook**: formatos raros (ex.: AVIF/JXL). Suporta JPG, PNG, GIF, BMP, WebP.
- **Página lenta na primeira vez**: ele descompacta o quadrinho para cache; depois abre na hora.

## Estrutura

```
core/     Java puro: lê CBR/CBZ, biblioteca (JSON), progresso, duas páginas
desktop/  JavaFX (notebook)
android/  App Android (ViewPager2 + PhotoView)
```
