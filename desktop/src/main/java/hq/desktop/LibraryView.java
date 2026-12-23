package hq.desktop;

import hq.core.Comic;
import hq.core.ComicArchive;
import hq.core.Library;
import hq.core.ReadingStats;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;

import java.io.File;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.prefs.Preferences;

/** Tela da biblioteca: continuar lendo, grade de capas, busca, filtros, coleções, backup. */
final class LibraryView extends BorderPane {
    private static final String ALL_COLLECTIONS = "Todas as coleções";
    private static final String[] COVER_SIZES = {"Pequenas", "Médias", "Grandes"};
    private static final double[] COVER_WIDTHS = {110, 150, 200};
    private static final double STRIP_W = 100;
    private static final Preferences PREFS = Preferences.userNodeForPackage(LibraryView.class);

    private final App app;
    private final Library lib;
    private final TilePane tile = new TilePane(16, 18);
    private final ScrollPane scroll = new ScrollPane(tile);
    private final TextField search = new TextField();
    private final ChoiceBox<Library.Filter> filterBox = new ChoiceBox<>();
    private final ChoiceBox<String> collBox = new ChoiceBox<>();
    private final ChoiceBox<Library.Sort> sortBox = new ChoiceBox<>();
    private final ChoiceBox<String> sizeBox = new ChoiceBox<>();
    private final Label status = new Label();
    private final Label empty = new Label("Nenhum quadrinho ainda.\nClique em “Adicionar pasta” e escolha onde estão seus .cbr / .cbz.");
    private final VBox recentBox = new VBox(6);
    private final HBox recentRow = new HBox(12);
    private final List<Card> cards = new ArrayList<>();
    private final Map<String, Card> cardById = new HashMap<>();
    private final Map<String, Card> recentById = new HashMap<>();
    private final ExecutorService coverPool = Executors.newFixedThreadPool(2, daemon("covers"));
    private final ExecutorService indexPool = Executors.newSingleThreadExecutor(daemon("index"));
    private final Set<String> selected = new LinkedHashSet<>();
    private final HBox selBar = new HBox(8);
    private final Label selCount = new Label();
    private int anchor = -1;
    private double cardW;
    private boolean updatingBoxes;
    private boolean visibleQueued;
    private String baseStatus = "";
    private String extraStatus = "";

    LibraryView(App app, Library lib) {
        this.app = app;
        this.lib = lib;
        int sizeIdx = Math.max(0, Math.min(PREFS.getInt("coverSize", 1), COVER_SIZES.length - 1));
        cardW = COVER_WIDTHS[sizeIdx];

        Button add = new Button("Adicionar pasta");
        add.setOnAction(e -> addFolder());
        Button rescan = new Button("Reescanear");
        rescan.setOnAction(e -> scan(savedFolders()));
        search.setPromptText("Buscar título ou coleção…");
        search.setPrefWidth(210);
        filterBox.getItems().addAll(Library.Filter.values());
        filterBox.setValue(Library.Filter.ALL);
        sortBox.getItems().addAll(Library.Sort.values());
        sortBox.setValue(Library.Sort.TITLE);
        collBox.setValue(ALL_COLLECTIONS);
        collBox.setPrefWidth(180);
        sizeBox.getItems().addAll(COVER_SIZES);
        sizeBox.setValue(COVER_SIZES[sizeIdx]);

        MenuButton backup = new MenuButton("Mais");
        MenuItem exp = new MenuItem("Exportar biblioteca…");
        exp.setOnAction(e -> exportLibrary());
        MenuItem imp = new MenuItem("Importar biblioteca…");
        imp.setOnAction(e -> importLibrary());
        MenuItem auto = new MenuItem("Onde ficam os backups automáticos…");
        auto.setOnAction(e -> info("Backups automáticos",
                "Uma cópia por dia (as 7 mais recentes) fica em:\n" + lib.backupDir().getAbsolutePath()));
        MenuItem dups = new MenuItem("Achar quadrinhos duplicados…");
        dups.setOnAction(e -> findDuplicates());
        MenuItem stats = new MenuItem("Estatísticas de leitura…");
        stats.setOnAction(e -> info("Estatísticas de leitura", ReadingStats.of(lib.all()).toText()));
        MenuItem syncItem = new MenuItem("Sincronizar agora");
        syncItem.setOnAction(e -> syncAsync(true));
        MenuItem organize = new MenuItem("Organizar pelo ComicInfo.xml");
        organize.setOnAction(e -> {
            int n = lib.organizeFromMetadata();
            refreshKeepScroll();
            info("Organizar pelo ComicInfo.xml", n > 0
                    ? n + " quadrinho(s) renomeado(s) ou movido(s) de coleção, usando série e número."
                    : "Nada a mudar: títulos e coleções que você personalizou não são alterados.");
        });
        backup.getItems().addAll(exp, imp, auto, new SeparatorMenuItem(), syncItem, organize,
                new SeparatorMenuItem(), dups, stats);

        search.textProperty().addListener((o, a, b) -> refresh());
        filterBox.valueProperty().addListener((o, a, b) -> { if (!updatingBoxes) refresh(); });
        collBox.valueProperty().addListener((o, a, b) -> { if (!updatingBoxes) refresh(); });
        sortBox.valueProperty().addListener((o, a, b) -> { if (!updatingBoxes) refresh(); });
        sizeBox.valueProperty().addListener((o, a, b) -> {
            int i = Math.max(0, Arrays.asList(COVER_SIZES).indexOf(b));
            cardW = COVER_WIDTHS[i];
            PREFS.putInt("coverSize", i);
            refreshKeepScroll();
        });

        Button settings = new Button("Configurações");
        settings.setOnAction(e -> SettingsDialog.show(app.stage()));

        ToolBar bar = new ToolBar(add, rescan, backup, settings, new Separator(), search, new Label("Mostrar:"), filterBox,
                collBox, new Label("Ordem:"), sortBox, new Label("Capas:"), sizeBox);
        setTop(bar);

        tile.setPadding(new Insets(18));
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        empty.getStyleClass().add("empty-hint");
        StackPane grid = new StackPane(scroll, empty);

        Label recentTitle = new Label("Continuar lendo");
        recentTitle.getStyleClass().add("section-title");
        recentRow.setPadding(new Insets(0, 0, 4, 0));
        ScrollPane recentScroll = new ScrollPane(recentRow);
        recentScroll.setFitToHeight(true);
        recentScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        recentScroll.setPrefViewportHeight(STRIP_W * 1.5 + 70);
        recentScroll.setMinHeight(STRIP_W * 1.5 + 92);
        recentScroll.setMaxHeight(STRIP_W * 1.5 + 92);
        recentBox.setPadding(new Insets(12, 18, 0, 18));
        recentBox.getChildren().addAll(recentTitle, recentScroll);
        recentBox.setVisible(false);
        recentBox.setManaged(false);

        buildSelectionBar();
        VBox center = new VBox(selBar, recentBox, grid);
        VBox.setVgrow(grid, Priority.ALWAYS);
        setCenter(center);

        status.getStyleClass().add("status");
        setBottom(status);

        // arrastar arquivos .cbz/.cbr ou pastas para dentro da janela
        setOnDragOver(e -> {
            if (e.getDragboard().hasFiles()) e.acceptTransferModes(TransferMode.COPY);
            e.consume();
        });
        setOnDragDropped(e -> {
            boolean ok = e.getDragboard().hasFiles();
            if (ok) handleDrop(e.getDragboard().getFiles());
            e.setDropCompleted(ok);
            e.consume();
        });

        // Esc limpa a seleção
        addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE && !selected.isEmpty() && !search.isFocused()) {
                clearSelection();
                e.consume();
            }
        });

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
        syncAsync(false);
    }

    private volatile boolean syncing;

    /** Sincroniza o progresso com a pasta compartilhada (se estiver configurada). */
    void syncAsync(boolean manual) {
        String dir = Cfg.syncDir();
        if (dir.isEmpty()) {
            if (manual) info("Sincronização", "Escolha a pasta de sincronização em Configurações → Biblioteca.");
            return;
        }
        if (syncing) return;
        syncing = true;
        Thread t = new Thread(() -> {
            try {
                Library.ImportResult r = lib.syncWithFolder(new File(dir), Cfg.deviceId());
                Platform.runLater(() -> {
                    syncing = false;
                    if (r.updated > 0 || r.added > 0) refreshKeepScroll();
                    if (manual || r.updated > 0) setExtra("Sincronizado: " + r.updated + " quadrinho(s) com progresso atualizado");
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    syncing = false;
                    if (manual) new Alert(Alert.AlertType.ERROR, "Não consegui sincronizar:\n" + e.getMessage()).showAndWait();
                    else setExtra("Falha ao sincronizar (confira a pasta)");
                });
            }
        }, "sync");
        t.setDaemon(true);
        t.start();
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
            Card card = new Card(c, cardW, true);
            cards.add(card);
            cardById.put(c.id, card);
        }
        tile.setPrefTileWidth(cardW);
        tile.getChildren().setAll(cards);
        Set<String> existing = new HashSet<>();
        for (Comic c : all) existing.add(c.id);
        selected.retainAll(existing);
        applySelection();
        empty.setVisible(all.isEmpty());

        // "Continuar lendo": só aparece na visão geral, sem busca nem filtro
        recentRow.getChildren().clear();
        recentById.clear();
        boolean general = filterBox.getValue() == Library.Filter.ALL && col == null
                && search.getText().trim().isEmpty();
        List<Comic> recent = general ? Library.recent(all, 12) : Collections.emptyList();
        for (Comic c : recent) {
            Card card = new Card(c, STRIP_W, false);
            card.load();
            recentRow.getChildren().add(card);
            recentById.put(c.id, card);
        }
        boolean showRecent = !recent.isEmpty();
        recentBox.setVisible(showRecent);
        recentBox.setManaged(showRecent);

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
            if (y + c.coverH + 90 >= top && y <= bottom) c.load(); else c.unload();
        }
    }

    private final class Card extends VBox {
        final Comic c;
        final double w;
        final double coverH;
        final ImageView iv = new ImageView();
        final Label sub = new Label();
        final Label badge = new Label("✓");
        final Label star = new Label("★");
        final Label later = new Label("DEPOIS");
        final ProgressBar bar = new ProgressBar();
        final Region selOverlay = new Region();
        final boolean selectable;
        boolean loaded;

        Card(Comic c, double w, boolean selectable) {
            this.c = c;
            this.selectable = selectable;
            this.w = w;
            this.coverH = w * 1.5;
            getStyleClass().add("card");
            setSpacing(5);
            setMinWidth(w);
            setPrefWidth(w);
            setMaxWidth(w);

            iv.setFitWidth(w);
            iv.setFitHeight(coverH);
            iv.setPreserveRatio(true);
            iv.setSmooth(true);

            Label ph = new Label(c.title);
            ph.setWrapText(true);
            ph.setMaxWidth(w - 24);
            ph.getStyleClass().add("placeholder");
            ph.visibleProperty().bind(iv.imageProperty().isNull());

            badge.getStyleClass().add("badge");
            star.getStyleClass().add("star");
            later.getStyleClass().add("later");
            bar.getStyleClass().add("thin-bar");
            bar.setPrefWidth(w);
            bar.setMaxWidth(w);

            selOverlay.getStyleClass().add("sel-overlay");
            selOverlay.setMouseTransparent(true);
            selOverlay.setVisible(false);
            StackPane cover = new StackPane(ph, iv, selOverlay, star, badge, later, bar);
            cover.getStyleClass().add("cover");
            cover.setMinSize(w, coverH);
            cover.setPrefSize(w, coverH);
            cover.setMaxSize(w, coverH);
            StackPane.setAlignment(badge, Pos.TOP_RIGHT);
            StackPane.setMargin(badge, new Insets(6));
            StackPane.setAlignment(star, Pos.TOP_LEFT);
            StackPane.setMargin(star, new Insets(4, 0, 0, 8));
            StackPane.setAlignment(later, Pos.BOTTOM_LEFT);
            StackPane.setMargin(later, new Insets(0, 0, 10, 6));
            StackPane.setAlignment(bar, Pos.BOTTOM_CENTER);

            Label title = new Label(c.title);
            title.getStyleClass().add("card-title");
            title.setWrapText(true);
            title.setMaxWidth(w);
            title.setMinHeight(34);
            title.setMaxHeight(34);
            sub.getStyleClass().add("card-sub");

            getChildren().addAll(cover, title, sub);
            update();

            setOnMouseClicked(e -> {
                if (e.getButton() != MouseButton.PRIMARY || !e.isStillSincePress()) return;
                if (!selectable) { app.open(c); return; }     // a faixa "Continuar lendo" sempre abre
                if (e.isShiftDown()) selectRange(c);
                else if (e.isShortcutDown() || !selected.isEmpty()) toggleSelect(c);
                else app.open(c);
            });
            setOnContextMenuRequested(e -> { menu().show(this, e.getScreenX(), e.getScreenY()); e.consume(); });
            String meta = c.series == null ? "" : "\n" + c.series + (c.number != null ? " #" + c.number : "")
                    + (c.year > 0 ? " (" + c.year + ")" : "") + (c.writer != null ? " — " + c.writer : "");
            Tooltip.install(this, new Tooltip(c.title + meta + "\n" + c.path));
        }

        void setSelected(boolean on) {
            selOverlay.setVisible(on);
            if (on) { if (!getStyleClass().contains("selected")) getStyleClass().add("selected"); }
            else getStyleClass().remove("selected");
        }

        void update() {
            badge.setVisible(c.read);
            star.setVisible(c.favorite);
            later.setVisible(c.readLater);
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
            MenuItem laterItem = new MenuItem(c.readLater ? "Tirar de “Ler depois”" : "Adicionar a “Ler depois”");
            laterItem.setOnAction(e -> { c.readLater = !c.readLater; lib.save(); refreshKeepScroll(); });
            MenuItem rename = new MenuItem("Renomear…");
            rename.setOnAction(e -> {
                TextInputDialog d = new TextInputDialog(c.title);
                d.setTitle("Renomear");
                d.setHeaderText("Novo título para “" + c.title + "”");
                d.setContentText("Título:");
                d.showAndWait().ifPresent(v -> {
                    String s = v.trim();
                    if (!s.isEmpty()) { c.title = s; lib.save(); refreshKeepScroll(); }
                });
            });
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
            return new ContextMenu(open, new SeparatorMenuItem(), read, fav, laterItem, rename, col, allRead,
                    allUnread, new SeparatorMenuItem(), remove);
        }
    }

    // ------------------------------------------------------------ seleção múltipla

    private void buildSelectionBar() {
        selBar.getStyleClass().add("sel-bar");
        selBar.setAlignment(Pos.CENTER_LEFT);
        selCount.getStyleClass().add("section-title");
        Button read = new Button("Marcar lidos");
        read.setOnAction(e -> bulk(c -> c.markRead(true)));
        Button unread = new Button("Marcar não lidos");
        unread.setOnAction(e -> bulk(c -> c.markRead(false)));
        Button fav = new Button("★ Favoritar");
        fav.setOnAction(e -> {
            boolean all = selectedComics().stream().allMatch(c -> c.favorite);
            bulk(c -> c.favorite = !all);
        });
        Button later = new Button("Ler depois");
        later.setOnAction(e -> {
            boolean all = selectedComics().stream().allMatch(c -> c.readLater);
            bulk(c -> c.readLater = !all);
        });
        Button col = new Button("Coleção…");
        col.setOnAction(e -> {
            TextInputDialog d = new TextInputDialog();
            d.setTitle("Coleção");
            d.setHeaderText("Nova coleção para " + selected.size() + " quadrinho(s)");
            d.setContentText("Nome:");
            d.showAndWait().ifPresent(v -> {
                String s = v.trim();
                if (!s.isEmpty()) bulk(c -> c.collection = s);
            });
        });
        Button remove = new Button("Remover");
        remove.setOnAction(e -> {
            ButtonType yes = new ButtonType("Remover", ButtonBar.ButtonData.OK_DONE);
            ButtonType no = new ButtonType("Cancelar", ButtonBar.ButtonData.CANCEL_CLOSE);
            Alert a = new Alert(Alert.AlertType.CONFIRMATION,
                    "Eles saem só da biblioteca. Os arquivos continuam no disco.", yes, no);
            a.setHeaderText("Remover " + selected.size() + " quadrinho(s) da biblioteca?");
            a.showAndWait().ifPresent(b -> {
                if (b != yes) return;
                for (Comic c : selectedComics()) lib.remove(c.id);
                lib.save();
                selected.clear();
                refreshKeepScroll();
            });
        });
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button all = new Button("Selecionar tudo");
        all.setOnAction(e -> { for (Card k : cards) selected.add(k.c.id); applySelection(); });
        Button clear = new Button("Limpar seleção");
        clear.setOnAction(e -> clearSelection());
        selBar.getChildren().addAll(selCount, read, unread, fav, later, col, remove, spacer, all, clear);
        selBar.setVisible(false);
        selBar.setManaged(false);
    }

    private List<Comic> selectedComics() {
        List<Comic> l = new ArrayList<>();
        for (String id : selected) {
            Comic c = lib.get(id);
            if (c != null) l.add(c);
        }
        return l;
    }

    private void bulk(java.util.function.Consumer<Comic> action) {
        for (Comic c : selectedComics()) action.accept(c);
        lib.save();
        refreshKeepScroll();
    }

    private int indexOfCard(String id) {
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).c.id.equals(id)) return i;
        return -1;
    }

    private void toggleSelect(Comic c) {
        if (!selected.remove(c.id)) selected.add(c.id);
        anchor = indexOfCard(c.id);
        applySelection();
    }

    /** Shift + clique: seleciona do último clicado até este. */
    private void selectRange(Comic c) {
        int to = indexOfCard(c.id);
        if (to < 0) return;
        int from = anchor >= 0 ? anchor : to;
        for (int i = Math.min(from, to); i <= Math.max(from, to); i++) selected.add(cards.get(i).c.id);
        anchor = to;
        applySelection();
    }

    private void clearSelection() {
        selected.clear();
        anchor = -1;
        applySelection();
    }

    private void applySelection() {
        for (Card k : cards) k.setSelected(selected.contains(k.c.id));
        boolean any = !selected.isEmpty();
        selBar.setVisible(any);
        selBar.setManaged(any);
        selCount.setText(selected.size() + " selecionado(s)");
    }

    // ------------------------------------------------------------- duplicados

    private void findDuplicates() {
        List<List<Comic>> groups = Library.findDuplicates(lib.all());
        if (groups.isEmpty()) {
            info("Duplicados", "Nenhum quadrinho duplicado encontrado.\n(São considerados duplicados os arquivos com o mesmo tamanho e o mesmo número de páginas.)");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (List<Comic> g : groups) {
            Comic keep = Library.pickToKeep(g);
            sb.append("• ").append(g.get(0).pageCount).append(" páginas\n");
            for (Comic c : g) sb.append(c == keep ? "    [fica]  " : "    [sai]   ").append(c.title).append("   —   ").append(c.path).append("\n");
            sb.append("\n");
        }
        TextArea ta = new TextArea(sb.toString());
        ta.setEditable(false);
        ta.setPrefSize(780, 360);
        ButtonType remove = new ButtonType("Remover as cópias extras", ButtonBar.ButtonData.OK_DONE);
        ButtonType close = new ButtonType("Fechar", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, "", remove, close);
        a.setTitle("Quadrinhos duplicados");
        a.setHeaderText(groups.size() + " grupo(s) de arquivos idênticos. As cópias extras saem só da biblioteca; os arquivos continuam no disco.");
        a.getDialogPane().setContent(ta);
        a.showAndWait().ifPresent(b -> {
            if (b != remove) return;
            int n = lib.removeExtraCopies(groups);
            refresh();
            info("Duplicados", n + " cópia(s) removida(s) da biblioteca.");
        });
    }

    // ---------------------------------------------------------- backup/troca

    private void info(String title, String text) {
        Alert a = new Alert(Alert.AlertType.INFORMATION, text);
        a.setTitle(title);
        a.setHeaderText(null);
        a.showAndWait();
    }

    private void exportLibrary() {
        FileChooser ch = new FileChooser();
        ch.setTitle("Exportar biblioteca");
        ch.setInitialFileName("leitor-hq-backup.json");
        ch.getExtensionFilters().add(new FileChooser.ExtensionFilter("Backup do Leitor HQ (*.json)", "*.json"));
        File f = ch.showSaveDialog(app.stage());
        if (f == null) return;
        try {
            lib.exportTo(f);
            info("Backup salvo", "Biblioteca exportada para:\n" + f.getAbsolutePath());
        } catch (Exception e) {
            new Alert(Alert.AlertType.ERROR, "Não consegui exportar:\n" + e.getMessage()).showAndWait();
        }
    }

    private void importLibrary() {
        FileChooser ch = new FileChooser();
        ch.setTitle("Importar biblioteca");
        ch.getExtensionFilters().add(new FileChooser.ExtensionFilter("Backup do Leitor HQ (*.json)", "*.json"));
        File f = ch.showOpenDialog(app.stage());
        if (f == null) return;
        try {
            Library.ImportResult r = lib.importFrom(f);
            refresh();
            indexPending();
            info("Importação concluída", r.updated + " quadrinho(s) com progresso atualizado\n"
                    + r.added + " adicionado(s)\n" + r.skipped + " ignorado(s) (arquivo não existe neste computador)");
        } catch (Exception e) {
            new Alert(Alert.AlertType.ERROR, "Não consegui importar:\n" + e.getMessage()).showAndWait();
        }
    }

    // ---------------------------------------------------------------- escanear

    /** Arquivos soltos entram direto; pastas são escaneadas. */
    private void handleDrop(List<File> files) {
        List<File> dirs = new ArrayList<>();
        int added = 0;
        for (File f : files) {
            if (f.isDirectory()) dirs.add(f);
            else if (lib.addFile(f) != null) added++;
        }
        if (!dirs.isEmpty()) {
            scan(dirs);
        } else {
            refresh();
            indexPending();
            setExtra(added + " quadrinho(s) adicionado(s)");
        }
    }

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
                int moved = lib.lastMoved();
                setExtra(added + " novos quadrinhos" + (moved > 0 ? " (" + moved + " movido(s) reconhecido(s), progresso mantido)" : ""));
                indexPending();
            });
        }, "scan");
        t.setDaemon(true);
        t.start();
    }

    /** Conta páginas e gera capas em segundo plano. */
    private void indexPending() {
        List<Comic> todo = new ArrayList<>();
        for (Comic c : lib.all()) if (c.pageCount == 0 || (c.pageCount > 0 && !c.metaChecked)) todo.add(c);
        if (todo.isEmpty()) return;
        final int total = todo.size();
        indexPool.submit(() -> {
            int done = 0;
            for (Comic c : todo) {
                done++;
                if (c.pageCount != 0 && c.metaChecked) continue;
                try {
                    if (c.pageCount == 0) {
                        ComicArchive.Info info = ComicArchive.inspect(c.file());
                        c.pageCount = info.pageCount > 0 ? info.pageCount : -1;
                        if (info.cover != null && Covers.save(c, info.cover)) c.hasCover = true;
                        lib.applyMetadata(c, info.meta, Cfg.useComicInfo());
                    } else {   // já indexado antes de existir a leitura do ComicInfo.xml
                        lib.applyMetadata(c, ComicArchive.readMetadata(c.file()), Cfg.useComicInfo());
                    }
                } catch (Exception | OutOfMemoryError e) {
                    if (c.pageCount == 0) c.pageCount = -1; else c.metaChecked = true;
                }
                final int d = done;
                Platform.runLater(() -> {
                    for (Map<String, Card> m : Arrays.asList(cardById, recentById)) {
                        Card card = m.get(c.id);
                        if (card != null) { card.update(); card.reloadCover(); }
                    }
                    setExtra("Indexando " + d + " / " + total);
                });
                if (done % 20 == 0) lib.save();
            }
            lib.save();
            Platform.runLater(() -> { setExtra(""); refreshKeepScroll(); }); // títulos e coleções podem ter mudado
        });
    }
}
