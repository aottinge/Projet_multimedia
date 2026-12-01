package fr.iutbm.generique.engine;

/** Reçoit l'avancement du traitement (appelé depuis le thread de traitement). */
public interface ProgressListener {
    /**
     * @param fraction avancement entre 0 et 1 (ou -1 si inconnu)
     * @param message  état lisible du traitement
     */
    void onProgress(double fraction, String message);

    ProgressListener NONE = (fraction, message) -> { };
}
