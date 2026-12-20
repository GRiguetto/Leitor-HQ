package hq.desktop;

/** Ponto de entrada separado (não herda de Application) para o JAR único funcionar com JavaFX. */
public final class Launcher {
    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        javafx.application.Application.launch(App.class, args);
    }
}
