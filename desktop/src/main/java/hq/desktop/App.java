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
import javafx.stage.Stage;

import java.io.File;
import java.util.List;

public final class App extends Application {
    private record Opened(List<File> pages, boolean[] wide) {}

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
        scene = new Scene(libraryView, 1150, 780);
        scene.getStylesheets().add(getClass().getResource("/style.css").toExternalForm());
        stage.setScene(scene);
        stage.setTitle("Leitor HQ");
        stage.setMinWidth(720);
        stage.setMinHeight(520);
        stage.setOnCloseRequest(e -> {
            if (reader != null) reader.dispose();
            lib.save();
            Platform.exit();
            System.exit(0);
        });
        stage.show();
        libraryView.start();
    }

    Stage stage() { return stage; }

    void showLibrary() {
        if (reader != null) { reader.dispose(); reader = null; }
        stage.setFullScreen(false);
        scene.setRoot(libraryView);
        stage.setTitle("Leitor HQ");
        libraryView.refreshKeepScroll();
    }

    void open(Comic c) {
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
                List<File> pages = PageCache.prepare(c.file(), c.id, Dirs.CACHE, (d, t) -> {
                    updateProgress(d, t);
                    updateMessage("Descompactando " + d + " / " + t);
                });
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
