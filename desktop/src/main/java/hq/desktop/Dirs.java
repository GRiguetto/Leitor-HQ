package hq.desktop;

import java.io.File;

/** Onde o app guarda seus dados: ~/.leitor-hq */
final class Dirs {
    static final File ROOT = new File(System.getProperty("user.home"), ".leitor-hq");
    static final File LIBRARY = new File(ROOT, "library.json");
    static final File CACHE = new File(ROOT, "cache");
    static final File COVERS = new File(ROOT, "covers");

    static void init() {
        ROOT.mkdirs();
        CACHE.mkdirs();
        COVERS.mkdirs();
    }

    private Dirs() {}
}
