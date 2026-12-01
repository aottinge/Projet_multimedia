package fr.iutbm.generique.ui;

/**
 * Point d'entrée « neutre » : permet de lancer l'application JavaFX depuis un IDE
 * ou un jar sans module-info (la classe principale ne doit pas hériter d'Application).
 */
public final class Launcher {
    public static void main(String[] args) {
        // Java2D sert uniquement au rendu du texte hors écran : pas de fenêtre AWT.
        System.setProperty("java.awt.headless", "true");
        MainApp.main(args);
    }
}
