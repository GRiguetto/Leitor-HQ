package hq.desktop;

import hq.core.Comic;
import hq.core.Library;
import hq.core.PageCache;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.io.File;
import java.util.List;
import java.util.prefs.Preferences;

public final class App extends Application {
    private record Opened(List<File> pages, boolean[] wide) {}

    private static final Preferences PREFS = Preferences.userNodeForPackage(App.class);

    private Stage stage;
    private Scene scene;
    private Library lib;
    private LibraryView libraryView;
    private ReaderView reader;

    @Override
    public void start(Stage primary) {
        Dirs.init();
        lib = Library.load(Dirs.LIBRARY);
        stage = primary;
        libraryView = new LibraryView(this, lib);
        double w = Math.max(720, PREFS.getDouble("win.w", 1150));
        double h = Math.max(520, PREFS.getDouble("win.h", 780));
        scene = new Scene(libraryView, w, h);
        scene.getStylesheets().add(getClass().getResource("/style.css").toExternalForm());
        stage.setScene(scene);
        stage.setTitle("Leitor HQ");
        stage.setMinWidth(720);
        stage.setMinHeight(520);
        double x = PREFS.getDouble("win.x", Double.NaN);
        double y = PREFS.getDouble("win.y", Double.NaN);
        if (!Double.isNaN(x) && !Double.isNaN(y) && !Screen.getScreensForRectangle(x, y, w, h).isEmpty()) {
            stage.setX(x);
            stage.setY(y);
        }
        stage.setMaximized(PREFS.getBoolean("win.max", false));
        stage.setOnCloseRequest(e -> {
            saveWindow();
            if (reader != null) reader.dispose();
            lib.save();
            Platform.exit();
            System.exit(0);
        });
        stage.show();
        libraryView.start();
        openFromArguments();
    }

    Stage stage() { return stage; }

    /** "Abrir com Leitor HQ" no gerenciador de arquivos: o caminho vem como argumento. */
    private void openFromArguments() {
        for (String a : getParameters().getUnnamed()) {
            File f;
            try {
                f = a.startsWith("file:") ? new File(java.net.URI.create(a)) : new File(a);
            } catch (Exception e) {
                continue;
            }
            Comic c = lib.addFile(f);
            if (c != null) {
                libraryView.refresh();
                Platform.runLater(() -> open(c));
                return;
            }
        }
    }

    /** Guarda tamanho e posição da janela para abrir do mesmo jeito da próxima vez. */
    private void saveWindow() {
        PREFS.putBoolean("win.max", stage.isMaximized());
        if (stage.isMaximized() || stage.isFullScreen() || stage.isIconified()) return;
        PREFS.putDouble("win.x", stage.getX());
        PREFS.putDouble("win.y", stage.getY());
        PREFS.putDouble("win.w", scene.getWidth());
        PREFS.putDouble("win.h", scene.getHeight());
    }

    void showLibrary() {
        if (reader != null) { reader.dispose(); reader = null; }
        stage.setFullScreen(false);
        scene.setRoot(libraryView);
        stage.setTitle("Leitor HQ");
        libraryView.refreshKeepScroll();
        libraryView.syncAsync(false);   // acabou de ler: publica o progresso na pasta compartilhada
    }

    void open(Comic c) {
        if (reader != null) { // veio do leitor (por exemplo, "próxima edição"): fecha o anterior
            reader.dispose();
            reader = null;
        }
        if (!c.file().isFile()) {
            new Alert(Alert.AlertType.ERROR, "O arquivo não existe mais:\n" + c.path).showAndWait();
            return;
        }
        Label msg = new Label("Abrindo “" + c.title + "”…");
        ProgressBar pb = new ProgressBar();
        pb.setPrefWidth(340);
        Button cancel = new Button("Cancelar");
        VBox box = new VBox(14, msg, pb, cancel);
        box.setAlignment(Pos.CENTER);
        scene.setRoot(new StackPane(box));

        Task<Opened> task = new Task<>() {
            @Override protected Opened call() throws Exception {
                List<File> pages = PageCache.prepare(c.file(), c.id, Dirs.CACHE, Cfg.cacheBytes(), (d, t) -> {
                    updateProgress(d, t);
                    updateMessage("Descompactando " + d + " / " + t);
                });
                if (!c.hasCover) { // quadrinho aberto direto, sem passar pela indexação: já aproveita para fazer a capa
                    try {
                        byte[] first = java.nio.file.Files.readAllBytes(pages.get(0).toPath());
                        if (Covers.save(c, first)) c.hasCover = true;
                    } catch (Exception ignored) {}
                }
                boolean[] wide = new boolean[pages.size()];
                for (int i = 0; i < wide.length; i++) wide[i] = PageLoader.isWide(pages.get(i));
                return new Opened(pages, wide);
            }
        };
        pb.progressProperty().bind(task.progressProperty());
        task.messageProperty().addListener((o, a, b) -> msg.setText(b));
        cancel.setOnAction(e -> { task.cancel(true); showLibrary(); });
        task.setOnSucceeded(e -> {
            if (task.isCancelled()) return;
            Opened o = task.getValue();
            c.pageCount = o.pages().size();
            reader = new ReaderView(this, lib, c, o.pages(), o.wide());
            scene.setRoot(reader);
            stage.setTitle(c.title + " — Leitor HQ");
        });
        task.setOnFailed(e -> {
            Throwable ex = task.getException();
            showLibrary();
            Alert a = new Alert(Alert.AlertType.ERROR, "Não consegui abrir este quadrinho:\n"
                    + (ex == null ? "erro desconhecido" : ex.getMessage()));
            a.showAndWait();
        });
        Thread t = new Thread(task, "open-comic");
        t.setDaemon(true);
        t.start();
    }
}
