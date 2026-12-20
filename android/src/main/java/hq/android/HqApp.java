package hq.android;

import android.app.Application;

import hq.core.Library;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HqApp extends Application {
    public static Library library;
    public static File pagesDir;
    public static File coversDir;
    /** Tarefas rápidas: carregar página/capa, salvar. */
    public static final ExecutorService IO = Executors.newFixedThreadPool(3);
    /** Indexação em fila (contar páginas e gerar capas). */
    public static final ExecutorService INDEX = Executors.newSingleThreadExecutor();

    @Override
    public void onCreate() {
        super.onCreate();
        pagesDir = new File(getCacheDir(), "pages");
        coversDir = new File(getFilesDir(), "covers");
        pagesDir.mkdirs();
        coversDir.mkdirs();
        library = Library.load(new File(getFilesDir(), "library.json"));
    }
}
