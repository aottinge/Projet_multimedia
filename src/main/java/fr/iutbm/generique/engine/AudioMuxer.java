package fr.iutbm.generique.engine;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Recopie la bande son de la vidéo d'origine dans la vidéo traitée, avec ffmpeg
 * (OpenCV ne gère que l'image).
 */
public final class AudioMuxer {

    /** Emplacements usuels, utiles quand l'appli est lancée depuis un IDE sans PATH complet. */
    private static final String[] EXTRA_DIRS = {"/opt/homebrew/bin", "/usr/local/bin", "/usr/bin"};

    private AudioMuxer() { }

    /** Cherche l'exécutable ffmpeg dans le PATH et quelques dossiers classiques. */
    public static Optional<Path> findFfmpeg() {
        String exe = System.getProperty("os.name").toLowerCase().contains("win") ? "ffmpeg.exe" : "ffmpeg";
        List<String> dirs = new ArrayList<>();
        String path = System.getenv("PATH");
        if (path != null) dirs.addAll(List.of(path.split(File.pathSeparator)));
        dirs.addAll(List.of(EXTRA_DIRS));
        for (String d : dirs) {
            Path p = Path.of(d, exe);
            if (Files.isExecutable(p)) return Optional.of(p);
        }
        return Optional.empty();
    }

    /**
     * ffmpeg -y -i video-sans-audio -i originale -map 0:v:0 -map 1:a? -c:v copy -c:a copy -shortest finale
     * <p>
     * Le « ? » de {@code 1:a?} évite l'échec si l'originale n'a pas de piste audio.
     */
    public static void mux(Path ffmpeg, Path silentVideo, Path originalVideo, Path output)
            throws VideoProcessingException {
        List<String> cmd = List.of(ffmpeg.toString(), "-y", "-loglevel", "error",
                "-i", silentVideo.toString(), "-i", originalVideo.toString(),
                "-map", "0:v:0", "-map", "1:a?", "-c:v", "copy", "-c:a", "copy", "-shortest",
                output.toString());
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            StringBuilder log = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) log.append(line).append('\n');
            }
            int code = p.waitFor();
            if (code != 0) {
                throw new VideoProcessingException(
                        "ffmpeg n'a pas pu ajouter la bande son (code " + code + ").\n" + log.toString().strip());
            }
        } catch (IOException e) {
            throw new VideoProcessingException("Impossible de lancer ffmpeg : " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VideoProcessingException("Ajout de la bande son interrompu.", e);
        }
    }
}
