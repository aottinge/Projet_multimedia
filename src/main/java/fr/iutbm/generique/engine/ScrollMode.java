package fr.iutbm.generique.engine;

/** Forme du générique. */
public enum ScrollMode {
    /** Défilement vertical classique, texte à plat. */
    STRAIGHT("Droit"),
    /** Défilement avec effet de profondeur (le texte rétrécit en s'éloignant). */
    PERSPECTIVE("Perspective");

    private final String label;

    ScrollMode(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
