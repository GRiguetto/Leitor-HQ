package hq.desktop;

import hq.core.Comic;
import hq.core.ComicArchive;
import hq.core.Library;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;

import java.io.File;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tela da biblioteca: grade de capas, busca, filtros (lido/não lido/favoritos), coleções. */
final class LibraryView extends BorderPane {
    private static final double CARD_W = 150, COVER_H = 225;
    private static final String ALL_COLLECTIONS = "Todas as coleções";

    private final App app;
    private final Library lib;
    private final TilePane tile = new TilePane(16, 18);
    private final ScrollPane scroll = new ScrollPane(tile);
    private final TextField search = new TextField();
    private final ChoiceBox<Library.Filter> filterBox = new ChoiceBox<>();
    private final ChoiceBox<String> collBox = new ChoiceBox<>();
    private final ChoiceBox<Library.Sort> sortBox = new ChoiceBox<>();
    private final Label status = new Label();
    private final Label empty = new Label("Nenhum quadrinho ainda.\nClique em “Adicionar pasta” e escolha onde estão seus .cbr / .cbz.");
    private final List<Card> cards = new ArrayList<>();
    private final Map<String, Card> cardById = new HashMap<>();
    private final ExecutorService coverPool = Executors.newFixedThreadPool(2, daemon("covers"));
    private final ExecutorService indexPool = Executors.newSingleThreadExecutor(daemon("index"));
    private boolean updatingBoxes;
    private boolean visibleQueued;
    private String baseStatus = "";
    private String extraStatus = "";

    LibraryView(App app, Library lib) {
        this.app = app;
        this.lib = lib;

        Button add = new Button("Adicionar pasta");
        add.setOnAction(e -> addFolder());
        Button rescan = new Button("Reescanear");
        rescan.setOnAction(e -> scan(savedFolders()));
        search.setPromptText("Buscar título ou coleção…");
        search.setPrefWidth(230);
        filterBox.getItems().addAll(Library.Filter.values());
        filterBox.setValue(Library.Filter.ALL);
        sortBox.getItems().addAll(Library.Sort.values());
        sortBox.setValue(Library.Sort.TITLE);
        collBox.setValue(ALL_COLLECTIONS);
        collBox.setPrefWidth(190);

        search.textProperty().addListener((o, a, b) -> refresh());
        filterBox.valueProperty().addListener((o, a, b) -> { if (!updatingBoxes) refresh(); });
        collBox.valueProperty().addListener((o, a, b) -> { if (!updatingBoxes) refresh(); });
        sortBox.valueProperty().addListener((o, a, b) -> { if (!updatingBoxes) refresh(); });

        ToolBar bar = new ToolBar(add, rescan, new Separator(), search, new Label("Mostrar:"), filterBox,
                collBox, new Label("Ordem:"), sortBox);
        setTop(bar);

        tile.setPadding(new Insets(18));
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        empty.getStyleClass().add("empty-hint");
        StackPane center = new StackPane(scroll, empty);
        setCenter(center);

        status.getStyleClass().add("status");
        setBottom(status);

        scroll.vvalueProperty().addListener((o, a, b) -> queueVisible());
        scroll.viewportBoundsProperty().addListener((o, a, b) -> queueVisible());
        tile.heightProperty().addListener((o, a, b) -> queueVisible());
    }

    private static java.util.concurrent.ThreadFactory daemon(String name) {
        return r -> { Thread t = new Thread(r, name); t.setDaemon(true); return t; };
    }

    void start() {
        refresh();
        indexPending();
    }

    // ------------------------------------------------------------- lista/cards

    void refreshKeepScroll() {
        double v = scroll.getVvalue();
        refresh();
        Platform.runLater(() -> scroll.setVvalue(v));
    }

    void refresh() {
        updatingBoxes = true;
        String keep = collBox.getValue();
        List<String> cols = new ArrayList<>();
        cols.add(ALL_COLLECTIONS);
        cols.addAll(lib.collections());
        collBox.getItems().setAll(cols);
        collBox.setValue(keep != null && cols.contains(keep) ? keep : ALL_COLLECTIONS);
        updatingBoxes = false;

        List<Comic> all = lib.all();
        String col = ALL_COLLECTIONS.equals(collBox.getValue()) ? null : collBox.getValue();
        List<Comic> list = Library.query(all, filterBox.getValue(), col, search.getText(), sortBox.getValue());

        cards.clear();
        cardById.clear();
        for (Comic c : list) {
            Card card = new Card(c);
            cards.add(card);
            cardById.put(c.id, card);
        }
        tile.getChildren().setAll(cards);
        empty.setVisible(all.isEmpty());
        long read = all.stream().filter(c -> c.read).count();
        baseStatus = list.size() + " de " + all.size() + " quadrinhos  ·  " + read + " lidos";
        renderStatus();
        queueVisible();
    }

    private void setExtra(String s) { extraStatus = s; renderStatus(); }

    private void renderStatus() {
        status.setText(extraStatus.isEmpty() ? baseStatus : baseStatus + "   |   " + extraStatus);
    }

    private void queueVisible() {
        if (visibleQueued) return;
        visibleQueued = true;
        Platform.runLater(() -> { visibleQueued = false; updateVisible(); });
    }

    /** Só carrega a capa de quem está na tela (e perto), para aguentar bibliotecas grandes. */
    private void updateVisible() {
        double vh = scroll.getViewportBounds().getHeight();
        double ch = tile.getHeight();
        double top = Math.max(0, ch - vh) * scroll.getVvalue() - 500;
        double bottom = top + vh + 1000;
        for (Card c : cards) {
            double y = c.getLayoutY();
            if (y + 330 >= top && y <= bottom) c.load(); else c.unload();
        }
    }

    private final class Card extends VBox {
        final Comic c;
        final ImageView iv = new ImageView();
        final Label sub = new Label();
        final Label badge = new Label("✓");
        final Label star = new Label("★");
        final ProgressBar bar = new ProgressBar();
        boolean loaded;

        Card(Comic c) {
            this.c = c;
            getStyleClass().add("card");
            setSpacing(5);
            setMinWidth(CARD_W);
            setPrefWidth(CARD_W);
            setMaxWidth(CARD_W);

            iv.setFitWidth(CARD_W);
            iv.setFitHeight(COVER_H);
            iv.setPreserveRatio(true);
            iv.setSmooth(true);

            Label ph = new Label(c.title);
            ph.setWrapText(true);
            ph.setMaxWidth(CARD_W - 24);
            ph.getStyleClass().add("placeholder");
            ph.visibleProperty().bind(iv.imageProperty().isNull());

            badge.getStyleClass().add("badge");
            star.getStyleClass().add("star");
            bar.getStyleClass().add("thin-bar");
            bar.setPrefWidth(CARD_W);
            bar.setMaxWidth(CARD_W);

            StackPane cover = new StackPane(ph, iv, star, badge, bar);
            cover.getStyleClass().add("cover");
            cover.setMinSize(CARD_W, COVER_H);
            cover.setPrefSize(CARD_W, COVER_H);
            cover.setMaxSize(CARD_W, COVER_H);
            StackPane.setAlignment(badge, Pos.TOP_RIGHT);
            StackPane.setMargin(badge, new Insets(6));
            StackPane.setAlignment(star, Pos.TOP_LEFT);
            StackPane.setMargin(star, new Insets(4, 0, 0, 8));
            StackPane.setAlignment(bar, Pos.BOTTOM_CENTER);

            Label title = new Label(c.title);
            title.getStyleClass().add("card-title");
            title.setWrapText(true);
            title.setMaxWidth(CARD_W);
            title.setMinHeight(34);
            title.setMaxHeight(34);
            sub.getStyleClass().add("card-sub");

            getChildren().addAll(cover, title, sub);
            update();

            setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && e.isStillSincePress()) app.open(c);
            });
            setOnContextMenuRequested(e -> { menu().show(this, e.getScreenX(), e.getScreenY()); e.consume(); });
            Tooltip.install(this, new Tooltip(c.title + "\n" + c.path));
        }

        void update() {
            badge.setVisible(c.read);
            star.setVisible(c.favorite);
            bar.setVisible(c.status() == Comic.Status.READING);
            bar.setProgress(c.progressPercent() / 100.0);
            String pages;
            if (c.pageCount > 0) {
                pages = c.status() == Comic.Status.READING
                        ? (c.lastPage + 1) + " / " + c.pageCount + " págs" : c.pageCount + " págs";
            } else if (c.pageCount < 0) {
                pages = "⚠ ilegível";
            } else {
                pages = "indexando…";
            }
            sub.setText(pages + "  ·  " + c.status().label);
        }

        void load() {
            if (loaded) return;
            loaded = true;
            File cf = Covers.file(c.id);
            if (!c.hasCover || !cf.isFile()) return;
            coverPool.submit(() -> {
                Image im = new Image(cf.toURI().toString(), 240, 0, true, true);
                Platform.runLater(() -> { if (loaded) iv.setImage(im); });
            });
        }

        void unload() {
            loaded = false;
            iv.setImage(null);
        }

        void reloadCover() {
            boolean was = loaded;
            unload();
            if (was) load();
        }

        ContextMenu menu() {
            MenuItem open = new MenuItem("Abrir");
            open.setOnAction(e -> app.open(c));
            MenuItem read = new MenuItem(c.read ? "Marcar como não lido" : "Marcar como lido");
            read.setOnAction(e -> { c.markRead(!c.read); lib.save(); refreshKeepScroll(); });
            MenuItem fav = new MenuItem(c.favorite ? "Tirar dos favoritos" : "Adicionar aos favoritos");
            fav.setOnAction(e -> { c.favorite = !c.favorite; lib.save(); refreshKeepScroll(); });
            MenuItem col = new MenuItem("Mudar coleção…");
            col.setOnAction(e -> {
                TextInputDialog d = new TextInputDialog(c.collection);
                d.setTitle("Coleção");
                d.setHeaderText("Coleção de “" + c.title + "”");
                d.setContentText("Nome:");
                d.showAndWait().ifPresent(v -> {
                    String s = v.trim();
                    if (!s.isEmpty()) { c.collection = s; lib.save(); refreshKeepScroll(); }
                });
            });
            MenuItem allRead = new MenuItem("Marcar a coleção inteira como lida");
            allRead.setOnAction(e -> {
                for (Comic o : lib.all()) if (Objects.equals(o.collection, c.collection)) o.markRead(true);
                lib.save();
                refreshKeepScroll();
            });
            MenuItem allUnread = new MenuItem("Marcar a coleção inteira como não lida");
            allUnread.setOnAction(e -> {
                for (Comic o : lib.all()) if (Objects.equals(o.collection, c.collection)) o.markRead(false);
                lib.save();
                refreshKeepScroll();
            });
            MenuItem remove = new MenuItem("Remover da biblioteca (não apaga o arquivo)");
            remove.setOnAction(e -> {
                lib.remove(c.id);
                lib.save();
                refreshKeepScroll();
            });
            return new ContextMenu(open, new SeparatorMenuItem(), read, fav, col, allRead, allUnread,
                    new SeparatorMenuItem(), remove);
        }
    }

    // ---------------------------------------------------------------- escanear

    private void addFolder() {
        DirectoryChooser ch = new DirectoryChooser();
        ch.setTitle("Escolha a pasta com seus quadrinhos");
        File d = ch.showDialog(app.stage());
        if (d != null) scan(Collections.singletonList(d));
    }

    private List<File> savedFolders() {
        List<File> l = new ArrayList<>();
        for (String p : lib.folders()) l.add(new File(p));
        return l;
    }

    private void scan(List<File> roots) {
        if (roots.isEmpty()) { addFolder(); return; }
        setExtra("Procurando quadrinhos…");
        Thread t = new Thread(() -> {
            int added = lib.scan(roots, (n, dir) -> {
                if (n % 25 == 0) Platform.runLater(() -> setExtra("Procurando… " + n + " encontrados"));
            });
            Platform.runLater(() -> {
                refresh();
                setExtra(added + " novos quadrinhos");
                indexPending();
            });
        }, "scan");
        t.setDaemon(true);
        t.start();
    }

    /** Conta páginas e gera capas em segundo plano. */
    private void indexPending() {
        List<Comic> todo = new ArrayList<>();
        for (Comic c : lib.all()) if (c.pageCount == 0) todo.add(c);
        if (todo.isEmpty()) return;
        final int total = todo.size();
        indexPool.submit(() -> {
            int done = 0;
            for (Comic c : todo) {
                done++;
                if (c.pageCount != 0) continue;
                try {
                    ComicArchive.Info info = ComicArchive.inspect(c.file());
                    c.pageCount = info.pageCount > 0 ? info.pageCount : -1;
                    if (info.cover != null && Covers.save(c, info.cover)) c.hasCover = true;
                } catch (Exception | OutOfMemoryError e) {
                    c.pageCount = -1;
                }
                final int d = done;
                Platform.runLater(() -> {
                    Card card = cardById.get(c.id);
                    if (card != null) { card.update(); card.reloadCover(); }
                    setExtra("Indexando " + d + " / " + total);
                });
                if (done % 20 == 0) lib.save();
            }
            lib.save();
            Platform.runLater(() -> setExtra(""));
        });
    }
}
