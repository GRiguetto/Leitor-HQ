package hq.desktop;

import hq.core.PageCache;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import java.io.File;

/** Janela de configurações do notebook. Tudo é salvo na hora. */
final class SettingsDialog {
    private SettingsDialog() {}

    static void show(Window owner) {
        Dialog<Void> d = new Dialog<>();
        d.initOwner(owner);
        d.setTitle("Configurações");
        d.setHeaderText(null);
        d.getDialogPane().getStylesheets().add(SettingsDialog.class.getResource("/style.css").toExternalForm());
        d.getDialogPane().getButtonTypes().add(new ButtonType("Fechar", ButtonBar.ButtonData.CANCEL_CLOSE));

        GridPane g = new GridPane();
        g.setHgap(18);
        g.setVgap(10);
        g.setPadding(new Insets(14));
        int[] row = {0};

        section(g, row, "Biblioteca");
        check(g, row, "Usar o ComicInfo.xml (série e número) como título e coleção dos quadrinhos novos", "comicInfo", true);
        Label syncPath = new Label(syncText());
        syncPath.setMaxWidth(380);
        Button pick = new Button("Escolher…");
        pick.setOnAction(e -> {
            javafx.stage.DirectoryChooser ch = new javafx.stage.DirectoryChooser();
            ch.setTitle("Pasta de sincronização (a mesma nos dois aparelhos)");
            File dir = ch.showDialog(d.getDialogPane().getScene().getWindow());
            if (dir != null) { Cfg.P.put("syncDir", dir.getAbsolutePath()); syncPath.setText(syncText()); }
        });
        Button off = new Button("Desativar");
        off.setOnAction(e -> { Cfg.P.remove("syncDir"); syncPath.setText(syncText()); });
        g.add(new Label("Pasta de sincronização"), 0, row[0]);
        g.add(new javafx.scene.layout.HBox(8, syncPath, pick, off), 1, row[0]++);
        Label syncNote = new Label("Aponte para uma pasta que o Syncthing, o Drive ou o Nextcloud sincronizam com o celular.");
        syncNote.setStyle("-fx-text-fill: #9a9ba3;");
        g.add(syncNote, 0, row[0]++, 2, 1);

        section(g, row, "Virar páginas");
        check(g, row, "Roda do mouse vira a página (com o zoom em 100%)", "wheel", true);
        check(g, row, "Clique nas laterais vira a página (com o zoom em 100%)", "click", true);
        choice(g, row, "Largura das zonas de clique", "zone", Cfg.ZONES, 1);

        section(g, row, "Zoom");
        choice(g, row, "Zoom máximo", "maxzoom", Cfg.MAX_ZOOMS, 2);

        section(g, row, "Leitura");
        check(g, row, "Capa sozinha no modo duas páginas", "coverAlone", true);
        choice(g, row, "Ao avançar na última página", "nextEd", Cfg.NEXT_EDITION, 0);
        check(g, row, "Pular as edições já lidas ao abrir a próxima", "nextSkip", false);
        check(g, row, "Esconder as barras ao entrar em tela cheia", "fsBars", true);

        section(g, row, "Memória e qualidade");
        choice(g, row, "Qualidade das páginas (vale para as próximas páginas)", "quality", Cfg.QUALITIES, 1);
        choice(g, row, "Tamanho máximo do cache", "cacheMb", Cfg.CACHE_LIMITS, 2);

        section(g, row, "Manutenção");
        Label cacheInfo = new Label(cacheText());
        Button clear = new Button("Limpar o cache de páginas");
        clear.setOnAction(e -> {
            File[] kids = Dirs.CACHE.listFiles();
            if (kids != null) for (File k : kids) PageCache.deleteRecursive(k);
            cacheInfo.setText(cacheText());
        });
        g.add(clear, 0, row[0]);
        g.add(cacheInfo, 1, row[0]++);
        Button reset = new Button("Restaurar configurações padrão");
        reset.setOnAction(e -> {
            ButtonType yes = new ButtonType("Restaurar", ButtonBar.ButtonData.OK_DONE);
            ButtonType no = new ButtonType("Cancelar", ButtonBar.ButtonData.CANCEL_CLOSE);
            Alert a = new Alert(Alert.AlertType.CONFIRMATION,
                    "Todas as opções voltam ao padrão. Sua biblioteca e seus marcadores não mudam.", yes, no);
            a.setHeaderText("Restaurar configurações?");
            a.showAndWait().ifPresent(b -> {
                if (b == yes) { Cfg.resetAll(); d.close(); show(owner); }
            });
        });
        g.add(reset, 0, row[0]++);

        Label note = new Label("Duas páginas, modo mangá e efeito ao virar ficam na barra do leitor.");
        note.setStyle("-fx-text-fill: #9a9ba3;");
        g.add(note, 0, row[0], 2, 1);

        d.getDialogPane().setContent(g);
        d.showAndWait();
    }

    private static String syncText() {
        String s = Cfg.syncDir();
        return s.isEmpty() ? "Desativada" : s;
    }

    private static String cacheText() {
        long mb = PageCache.sizeOf(Dirs.CACHE) / (1024 * 1024);
        return "Ocupando " + mb + " MB";
    }

    private static void section(GridPane g, int[] row, String text) {
        Label l = new Label(text);
        l.setStyle("-fx-font-weight: bold; -fx-text-fill: #e5a00d; -fx-padding: 8 0 0 0;");
        g.add(l, 0, row[0]++, 2, 1);
    }

    private static void check(GridPane g, int[] row, String text, String key, boolean def) {
        CheckBox cb = new CheckBox(text);
        cb.setSelected(Cfg.P.getBoolean(key, def));
        cb.selectedProperty().addListener((o, a, b) -> Cfg.P.putBoolean(key, b));
        g.add(cb, 0, row[0]++, 2, 1);
    }

    private static void choice(GridPane g, int[] row, String text, String key, String[] options, int def) {
        ChoiceBox<String> box = new ChoiceBox<>();
        box.getItems().addAll(options);
        box.setValue(options[Cfg.idx(key, def, options.length)]);
        box.valueProperty().addListener((o, a, b) -> Cfg.P.putInt(key, box.getItems().indexOf(b)));
        g.add(new Label(text), 0, row[0]);
        g.add(box, 1, row[0]++);
    }
}
