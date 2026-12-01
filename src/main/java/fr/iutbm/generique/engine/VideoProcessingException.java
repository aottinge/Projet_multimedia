package fr.iutbm.generique.engine;

/**
 * Erreur de traitement dont le message est destiné à l'utilisateur final
 * (il doit donc être compréhensible par un non-spécialiste).
 */
public class VideoProcessingException extends Exception {
    public VideoProcessingException(String message) {
        super(message);
    }

    public VideoProcessingException(String message, Throwable cause) {
        super(message, cause);
    }
}
