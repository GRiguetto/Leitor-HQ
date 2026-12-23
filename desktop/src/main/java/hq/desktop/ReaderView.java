package hq.desktop;

import hq.core.Comic;
import hq.core.Library;
import hq.core.Spreads;
import javafx.animation.*;
import javafx.application.Platform;
import javafx.event.EventHandler;
import javafx.geometry.NodeOrientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.util.Duration;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.prefs.Preferences;

/** Leitor: uma ou duas páginas, zoom, efeito ao virar, marcador de página, modo mangá, tela cheia. */
final class ReaderView extends BorderPane {
    enum Fx {
        SLIDE("Deslizar"), FADE("Desvanecer"), FLIP("Virar página"), NONE("Nenhum");
        final String label;
        Fx(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    private static final class Shown {
        final int[] pages;
        final List<Image> imgs;
        final List<ImageView> views = new ArrayList<>();
        final HBox box = new HBox();

        Shown(int[] pages, List<Image> imgs) {
            this.pages = pages;
            this.imgs = imgs;
            for (Image im : imgs) {
                ImageView v = new ImageView(im);
                v.setPreserveRatio(true);
                v.setSmooth(true);
                views.add(v);
            }
            box.setAlignment(Pos.CENTER);
            box.getChildren().addAll(views);
        }
    }

    private static final Preferences PREFS = Preferences.userNodeForPackage(ReaderView.class);

    private final App app;
    private final Library lib;
    private final Comic comic;
    private final List<File> pages;
    private final boolean[] wide;

    private List<int[]> spreads = new ArrayList<>();
    private int cur = -1;      // tela que está aparecendo
    private int want = 0;      // tela que o usuário pediu (pode ainda estar carregando)
    private int req = 0;
    private double zoom = 1.0;
    private boolean twoPage = PREFS.getBoolean("twoPage", false);
    private boolean rtl = PREFS.getBoolean("rtl", false);
    private Fx fx = parseFx(PREFS.get("fx", "SLIDE"));
    private boolean adjusting;
    private long lastWheel;

    private final ScrollPane scroll = new ScrollPane();
    private final StackPane holder = new StackPane();
    private final Label pageLabel = new Label();
    private final Label endHint = new Label();
    private boolean navigating;
    private boolean disposed;
    private final long openedAt = System.currentTimeMillis();
    private final Label zoomLabel = new Label("100%");
    private final Slider slider = new Slider();
    private final Button starBtn = new Button();
    private final MenuButton marks = new MenuButton("Marcadores");
    private final ToolBar top = new ToolBar();
    private ToggleButton twoBtn, rtlBtn;
    private final HBox bottom = new HBox(10);
    private final PauseTransition saveTimer = new PauseTransition(Duration.seconds(1));
    private final ExecutorService pool = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "page-loader");
        t.setDaemon(true);
        return t;
    });
    private final Map<Integer, CompletableFuture<Image>> cache = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, CompletableFuture<Image>> e) {
            return size() > 10;
        }
    };
    private Shown shown;
    private Animation running;
    private final EventHandler<KeyEvent> keyHandler = this::onKey;

    ReaderView(App app, Library lib, Comic comic, List<File> pages, boolean[] wide) {
        this.app = app;
        this.lib = lib;
        this.comic = comic;
        this.pages = pages;
        this.wide = wide;
        getStyleClass().add("reader");

        buildBars();

        holder.getStyleClass().add("reader-holder");
        holder.minWidthProperty().bind(scroll.widthProperty().subtract(2));
        holder.minHeightProperty().bind(scroll.heightProperty().subtract(2));
        scroll.setContent(holder);
        scroll.getStyleClass().add("reader-scroll");
        scroll.setPannable(true);
        applyBarPolicy();
        setCenter(scroll);
        setTop(top);
        setBottom(bottom);

        scroll.widthProperty().addListener((o, a, b) -> resizeShown());
        scroll.heightProperty().addListener((o, a, b) -> resizeShown());

        scroll.addEventFilter(ScrollEvent.SCROLL, e -> {
            if (e.isControlDown()) {
                zoomBy(e.getDeltaY() > 0 ? 1.15 : 1 / 1.15);
                e.consume();
            } else if (zoom <= 1.001) {
                long now = System.currentTimeMillis();
                if (Cfg.wheelTurns() && now - lastWheel > 220 && e.getDeltaY() != 0) {
                    lastWheel = now;
                    step(e.getDeltaY() < 0 ? 1 : -1);
                }
                e.consume();
            }
        });
        scroll.addEventFilter(ZoomEvent.ZOOM, e -> { zoomBy(e.getZoomFactor()); e.consume(); });
        scroll.setOnMouseClicked(e -> {
            if (e.getButton() != MouseButton.PRIMARY || !e.isStillSincePress() || zoom > 1.001
                    || !Cfg.clickTurns()) return;
            double x = e.getX() / Math.max(1, scroll.getWidth());
            double zone = Cfg.zoneFraction();
            if (x < zone) stepVisual(-1);
            else if (x > 1 - zone) stepVisual(1);
        });

        sceneProperty().addListener((o, old, s) -> {
            if (old != null) old.removeEventFilter(KeyEvent.KEY_PRESSED, keyHandler);
            if (s != null) s.addEventFilter(KeyEvent.KEY_PRESSED, keyHandler);
        });

        saveTimer.setOnFinished(e -> lib.save());
        applyOrientation();
        int start = comic.read && comic.lastPage >= pages.size() - 1 ? 0 : comic.lastPage;
        rebuildSpreads(start);
    }

    private static Fx parseFx(String s) {
        try { return Fx.valueOf(s); } catch (Exception e) { return Fx.SLIDE; }
    }

    // ---------------------------------------------------------------- barras

    private void buildBars() {
        Button back = new Button("◀ Biblioteca");
        back.setOnAction(e -> app.showLibrary());
        Label title = new Label(comic.title);
        title.getStyleClass().add("reader-label");
        title.setMaxWidth(200);

        twoBtn = new ToggleButton("Duas páginas");
        twoBtn.setSelected(twoPage);
        twoBtn.setOnAction(e -> setTwoPage(twoBtn.isSelected()));
        rtlBtn = new ToggleButton("Mangá ◀");
        rtlBtn.setSelected(rtl);
        rtlBtn.setOnAction(e -> setRtl(rtlBtn.isSelected()));

        ChoiceBox<Fx> fxBox = new ChoiceBox<>();
        fxBox.getItems().addAll(Fx.values());
        fxBox.setValue(fx);
        fxBox.valueProperty().addListener((o, a, b) -> {
            if (b == null) return;
            fx = b;
            PREFS.put("fx", b.name());
        });

        Button zOut = new Button("−");
        zOut.setOnAction(e -> zoomBy(1 / 1.25));
        Button zIn = new Button("+");
        zIn.setOnAction(e -> zoomBy(1.25));
        Button fit = new Button("Ajustar");
        fit.setOnAction(e -> setZoom(1));
        Button fitW = new Button("Largura");
        fitW.setOnAction(e -> fitWidth());
        zoomLabel.getStyleClass().add("reader-label");
        zoomLabel.setMinWidth(44);

        starBtn.setOnAction(e -> toggleBookmark());
        marks.setOnShowing(e -> rebuildMarks());
        Button coverBtn = new Button("Capa");
        coverBtn.setTooltip(new Tooltip("Usar esta página como capa do quadrinho"));
        coverBtn.setOnAction(e -> useAsCover());
        Button cfgBtn = new Button("Config.");
        cfgBtn.setOnAction(e -> SettingsDialog.show(app.stage()));
        Button full = new Button("Tela cheia");
        full.setOnAction(e -> toggleFullscreen());

        top.getItems().addAll(back, title, new Separator(), twoBtn, rtlBtn, new Label("Efeito:"), fxBox,
                new Separator(), zOut, zoomLabel, zIn, fit, fitW, new Separator(), starBtn, marks, coverBtn, cfgBtn, full);

        for (Node n : top.getItems()) if (n instanceof Region) ((Region) n).setMinWidth(Region.USE_PREF_SIZE);

        Button prev = new Button("◀");
        prev.setOnAction(e -> stepVisual(-1));
        Button next = new Button("▶");
        next.setOnAction(e -> stepVisual(1));
        slider.setMin(1);
        slider.setMax(Math.max(2, pages.size()));
        slider.setBlockIncrement(1);
        slider.valueProperty().addListener((o, a, b) -> {
            if (!adjusting && !slider.isValueChanging()) goToPage((int) Math.round(b.doubleValue()) - 1);
        });
        slider.valueChangingProperty().addListener((o, a, changing) -> {
            if (!changing && !adjusting) goToPage((int) Math.round(slider.getValue()) - 1);
        });
        HBox.setHgrow(slider, Priority.ALWAYS);
        endHint.getStyleClass().add("reader-label");
        endHint.setStyle("-fx-text-fill: #e5a00d;");
        endHint.setMaxWidth(340);
        endHint.setVisible(false);
        endHint.setManaged(false);
        pageLabel.getStyleClass().add("reader-label");
        pageLabel.setMinWidth(110);
        pageLabel.setAlignment(Pos.CENTER_RIGHT);
        bottom.setAlignment(Pos.CENTER);
        bottom.setStyle("-fx-padding: 8 12 8 12; -fx-background-color: #1d1e22;");
        bottom.getChildren().addAll(prev, slider, next, endHint, pageLabel);
    }

    private void applyOrientation() {
        slider.setNodeOrientation(rtl ? NodeOrientation.RIGHT_TO_LEFT : NodeOrientation.LEFT_TO_RIGHT);
    }

    // ---------------------------------------------------------- navegação

    private void rebuildSpreads(int page) {
        spreads = Spreads.build(pages.size(), wide, twoPage, Cfg.coverAlone());
        cur = -1;
        showSpread(Spreads.indexOfPage(spreads, page), 0);
    }

    private void setTwoPage(boolean v) {
        int page = cur >= 0 ? spreads.get(cur)[0] : 0;
        twoPage = v;
        PREFS.putBoolean("twoPage", v);
        rebuildSpreads(page);
    }

    private void setRtl(boolean v) {
        int page = cur >= 0 ? spreads.get(cur)[0] : 0;
        rtl = v;
        PREFS.putBoolean("rtl", v);
        applyOrientation();
        rebuildSpreads(page);
    }

    /** +1 = próxima página (na ordem de leitura), -1 = anterior. */
    private void step(int d) {
        int target = want + d;
        if (target >= spreads.size()) { // tentou avançar depois da última página
            if (d > 0) onEndReached();
            return;
        }
        if (target < 0) return;
        showSpread(target, d);
    }

    /** A próxima edição da coleção (ou null), conforme as configurações. */
    private Comic findNextEdition() {
        return Library.nextInCollection(lib.all(), comic, Cfg.nextSkipRead(), c -> c.file().isFile());
    }

    /** Passou da última página: abre a próxima edição (direto ou perguntando), se houver. */
    private void onEndReached() {
        if (navigating || Cfg.nextEdition() == 2) return;
        Comic next = findNextEdition();
        if (next == null) return;
        if (Cfg.nextEdition() == 1) {
            ButtonType open = new ButtonType("Abrir", ButtonBar.ButtonData.OK_DONE);
            ButtonType stay = new ButtonType("Ficar aqui", ButtonBar.ButtonData.CANCEL_CLOSE);
            Alert a = new Alert(Alert.AlertType.CONFIRMATION, next.title, open, stay);
            a.setHeaderText("Abrir a próxima edição?");
            a.initOwner(app.stage());
            if (a.showAndWait().orElse(stay) != open) return;
        }
        navigating = true;
        saveTimer.stop();
        lib.save();
        app.open(next);
    }

    /** +1 = para a direita da tela, -1 = para a esquerda (no modo mangá, direita = anterior). */
    private void stepVisual(int v) { step(rtl ? -v : v); }

    private void goToPage(int page) {
        if (spreads.isEmpty()) return;
        page = Math.max(0, Math.min(page, pages.size() - 1));
        int idx = Spreads.indexOfPage(spreads, page);
        if (idx == want && cur == want) return;
        showSpread(idx, idx >= want ? 1 : -1);
    }

    private CompletableFuture<Image> loadPage(int p) {
        synchronized (cache) {
            CompletableFuture<Image> f = cache.get(p);
            if (f == null) {
                f = CompletableFuture.supplyAsync(() -> {
                    try { return PageLoader.load(pages.get(p)); }
                    catch (IOException e) { throw new CompletionException(e); }
                }, pool);
                cache.put(p, f);
            }
            return f;
        }
    }

    private void showSpread(int idx, int dir) {
        if (idx < 0 || idx >= spreads.size()) return;
        want = idx;
        final int my = ++req;
        final int[] sp = spreads.get(idx);
        final List<CompletableFuture<Image>> fs = new ArrayList<>();
        for (int p : sp) fs.add(loadPage(p));
        CompletableFuture.allOf(fs.toArray(new CompletableFuture[0])).whenComplete((v, err) ->
                Platform.runLater(() -> {
                    if (my != req) return; // o usuário já pediu outra página
                    List<Image> imgs = new ArrayList<>();
                    boolean failed = false;
                    for (CompletableFuture<Image> f : fs) {
                        Image im = f.isCompletedExceptionally() ? null : f.getNow(null);
                        if (im == null) { failed = true; im = blank(); }
                        imgs.add(im);
                    }
                    if (rtl && imgs.size() == 2) Collections.reverse(imgs);
                    place(idx, sp, imgs, dir, failed);
                }));
    }

    private static Image blank() {
        WritableImage w = new WritableImage(70, 100);
        PixelWriter pw = w.getPixelWriter();
        for (int y = 0; y < 100; y++) for (int x = 0; x < 70; x++) pw.setColor(x, y, Color.web("#2b2c31"));
        return w;
    }

    private void place(int idx, int[] sp, List<Image> imgs, int dir, boolean failed) {
        finishRunning();
        Shown old = shown;
        Shown now = new Shown(sp, imgs);
        shown = now;
        boolean sameSpot = idx == cur;
        cur = idx;
        sizeShown(now);
        holder.getChildren().add(now.box);
        scroll.setVvalue(0);
        scroll.setHvalue(0.5);
        if (old == null || fx == Fx.NONE || dir == 0 || sameSpot) {
            if (old != null) holder.getChildren().remove(old.box);
        } else {
            animate(old, now, dir);
        }
        updateUi(failed);
        persist(sp);
        prefetch(idx);
    }

    private void animate(Shown old, Shown now, int dir) {
        double w = scroll.getWidth();
        double dx = w * dir * (rtl ? -1 : 1);
        Duration d = Duration.millis(260);
        Animation a;
        switch (fx) {
            case SLIDE: {
                now.box.setTranslateX(dx);
                TranslateTransition t1 = new TranslateTransition(d, now.box);
                t1.setToX(0);
                TranslateTransition t2 = new TranslateTransition(d, old.box);
                t2.setToX(-dx);
                a = new ParallelTransition(t1, t2);
                break;
            }
            case FADE: {
                now.box.setOpacity(0);
                FadeTransition f1 = new FadeTransition(d, now.box);
                f1.setToValue(1);
                FadeTransition f2 = new FadeTransition(d, old.box);
                f2.setToValue(0);
                a = new ParallelTransition(f1, f2);
                break;
            }
            default: { // FLIP: a página atual "fecha" e a nova "abre"
                now.box.setScaleX(0);
                ScaleTransition s1 = new ScaleTransition(Duration.millis(140), old.box);
                s1.setToX(0);
                ScaleTransition s2 = new ScaleTransition(Duration.millis(140), now.box);
                s2.setToX(1);
                a = new SequentialTransition(s1, s2);
            }
        }
        a.setOnFinished(e -> {
            holder.getChildren().remove(old.box);
            running = null;
        });
        running = a;
        a.play();
    }

    private void finishRunning() {
        if (running != null) { running.stop(); running = null; }
        if (shown != null) {
            holder.getChildren().removeIf(n -> n != shown.box);
            shown.box.setTranslateX(0);
            shown.box.setOpacity(1);
            shown.box.setScaleX(1);
        }
    }

    private void prefetch(int idx) {
        for (int d : new int[]{1, 2, -1}) {
            int i = idx + d;
            if (i < 0 || i >= spreads.size()) continue;
            for (int p : spreads.get(i)) loadPage(p);
        }
    }

    // -------------------------------------------------------------- tamanho/zoom

    private void sizeShown(Shown s) {
        double vw = scroll.getWidth() - 2, vh = scroll.getHeight() - 2;
        if (vw <= 0 || vh <= 0) return;
        double total = 0;
        for (Image im : s.imgs) total += im.getWidth() / im.getHeight();
        double fitH = Math.min(vw / total, vh);
        for (ImageView v : s.views) v.setFitHeight(fitH * zoom);
    }

    private void resizeShown() { if (shown != null) sizeShown(shown); }

    private void applyBarPolicy() {
        ScrollPane.ScrollBarPolicy p = zoom > 1.001 ? ScrollPane.ScrollBarPolicy.AS_NEEDED : ScrollPane.ScrollBarPolicy.NEVER;
        scroll.setHbarPolicy(p);
        scroll.setVbarPolicy(p);
    }

    private void setZoom(double z) {
        zoom = Math.max(1.0, Math.min(Cfg.maxZoom(), z));
        applyBarPolicy();
        resizeShown();
        zoomLabel.setText(Math.round(zoom * 100) + "%");
    }

    private void zoomBy(double f) { setZoom(zoom * f); }

    private void fitWidth() {
        if (shown == null) return;
        double vw = scroll.getWidth() - 2, vh = scroll.getHeight() - 2;
        double total = 0;
        for (Image im : shown.imgs) total += im.getWidth() / im.getHeight();
        double base = Math.min(vw / total, vh);
        setZoom(Math.max(1, (vw / total) / base));
    }

    // ------------------------------------------------------ progresso/marcadores

    private void persist(int[] sp) {
        comic.lastPage = sp[0];
        comic.pageCount = pages.size();
        comic.lastOpenedAt = System.currentTimeMillis();
        if (sp[sp.length - 1] >= pages.size() - 1) comic.read = true; // chegou na última página
        saveTimer.playFromStart();
    }

    private void updateUi(boolean failed) {
        int[] sp = spreads.get(cur);
        String t = sp.length == 2 ? (sp[0] + 1) + "–" + (sp[1] + 1) : String.valueOf(sp[0] + 1);
        pageLabel.setText(t + " / " + pages.size() + (failed ? " ⚠" : ""));
        adjusting = true;
        slider.setValue(sp[0] + 1);
        adjusting = false;
        starBtn.setText(isBookmarked(sp) ? "★ Salva" : "☆ Salvar página");
        updateEndHint();
    }

    /** Na última tela, avisa que dá para abrir a próxima edição vendo mais uma vez a seta/clique para a frente. */
    private void updateEndHint() {
        String text = "";
        if (cur == spreads.size() - 1 && Cfg.nextEdition() != 2) {
            Comic next = findNextEdition();
            text = next != null ? "Fim. Avance de novo para abrir: " + next.title : "Fim da coleção";
        }
        endHint.setText(text);
        endHint.setVisible(!text.isEmpty());
        endHint.setManaged(!text.isEmpty());
    }

    private boolean isBookmarked(int[] sp) {
        for (int p : sp) if (comic.isBookmarked(p)) return true;
        return false;
    }

    private void toggleBookmark() {
        if (cur < 0) return;
        int[] sp = spreads.get(cur);
        if (isBookmarked(sp)) {
            for (int p : sp) if (comic.isBookmarked(p)) comic.toggleBookmark(p);
        } else {
            comic.toggleBookmark(sp[0]);
        }
        lib.save();
        updateUi(false);
    }

    /** A página que está na tela (a primeira, no modo duas páginas) vira a capa do quadrinho. */
    private void useAsCover() {
        if (cur < 0) return;
        int page = spreads.get(cur)[0];
        Alert a;
        try {
            byte[] data = java.nio.file.Files.readAllBytes(pages.get(page).toPath());
            if (Covers.save(comic, data)) {
                comic.hasCover = true;
                lib.save();
                a = new Alert(Alert.AlertType.INFORMATION, "A página " + (page + 1) + " agora é a capa deste quadrinho.");
            } else {
                a = new Alert(Alert.AlertType.ERROR, "Não consegui usar esta página como capa.");
            }
        } catch (IOException ex) {
            a = new Alert(Alert.AlertType.ERROR, "Não consegui ler a página: " + ex.getMessage());
        }
        a.setHeaderText(null);
        a.showAndWait();
    }

    private void rebuildMarks() {
        marks.getItems().clear();
        if (comic.bookmarks == null || comic.bookmarks.isEmpty()) {
            MenuItem none = new MenuItem("Nenhuma página salva");
            none.setDisable(true);
            marks.getItems().add(none);
            return;
        }
        for (int p : new ArrayList<>(comic.bookmarks)) {
            MenuItem mi = new MenuItem("Página " + (p + 1));
            mi.setOnAction(e -> goToPage(p));
            marks.getItems().add(mi);
        }
    }

    // ----------------------------------------------------------------- teclado

    private void onKey(KeyEvent e) {
        boolean handled = true;
        switch (e.getCode()) {
            case RIGHT: stepVisual(1); break;
            case LEFT: stepVisual(-1); break;
            case PAGE_DOWN: case SPACE: step(1); break;
            case PAGE_UP: case BACK_SPACE: step(-1); break;
            case HOME: goToPage(0); break;
            case END: goToPage(pages.size() - 1); break;
            case PLUS: case ADD: case EQUALS: zoomBy(1.25); break;
            case MINUS: case SUBTRACT: zoomBy(1 / 1.25); break;
            case DIGIT0: case NUMPAD0: setZoom(1); break;
            case D: twoBtn.fire(); break; // inverte a seleção e chama a ação
            case M: rtlBtn.fire(); break;
            case B: toggleBookmark(); break;
            case F: case F11: toggleFullscreen(); break;
            case ESCAPE:
                if (app.stage().isFullScreen()) toggleFullscreen(); else app.showLibrary();
                break;
            default: handled = false;
        }
        if (handled) e.consume();
    }

    private void toggleFullscreen() {
        boolean fs = !app.stage().isFullScreen();
        app.stage().setFullScreen(fs);
        boolean hide = fs && Cfg.fullscreenHidesBars();
        for (Node n : new Node[]{top, bottom}) { n.setVisible(!hide); n.setManaged(!hide); }
    }

    void dispose() {
        if (disposed) return;
        disposed = true;
        // soma o tempo desta leitura (no máximo 3 h por vez, para não contar janela esquecida aberta)
        comic.readSeconds += Math.min((System.currentTimeMillis() - openedAt) / 1000, 3 * 3600);
        saveTimer.stop();
        if (getScene() != null) getScene().removeEventFilter(KeyEvent.KEY_PRESSED, keyHandler);
        if (running != null) running.stop();
        pool.shutdownNow();
        lib.save();
    }
}
