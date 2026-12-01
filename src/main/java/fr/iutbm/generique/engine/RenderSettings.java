package fr.iutbm.generique.engine;

import java.awt.Color;
import java.nio.file.Path;

/**
 * Paramètres complets d'un rendu.
 *
 * @param inputVideo   vidéo d'origine
 * @param creditsFile  fichier texte du générique (UTF-8, une ligne par ligne de générique)
 * @param outputVideo  vidéo produite (.mp4 ou .avi)
 * @param speed        vitesse de défilement en pixels par seconde
 * @param fontSize     taille de la police en pixels
 * @param fontFamily   nom de la police (ex. "SansSerif")
 * @param textColor    couleur du texte
 * @param mode         générique droit ou en perspective
 * @param keepAudio    recopier la bande son d'origine (nécessite ffmpeg)
 */
public record RenderSettings(
        Path inputVideo,
        Path creditsFile,
        Path outputVideo,
        double speed,
        int fontSize,
        String fontFamily,
        Color textColor,
        ScrollMode mode,
        boolean keepAudio) {

    public RenderSettings {
        if (speed <= 0) throw new IllegalArgumentException("La vitesse doit être strictement positive.");
        if (fontSize <= 0) throw new IllegalArgumentException("La taille de police doit être strictement positive.");
        if (fontFamily == null || fontFamily.isBlank()) fontFamily = "SansSerif";
        if (textColor == null) textColor = Color.WHITE;
        if (mode == null) mode = ScrollMode.STRAIGHT;
    }
}
