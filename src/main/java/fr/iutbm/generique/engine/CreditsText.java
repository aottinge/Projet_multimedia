package fr.iutbm.generique.engine;

import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Contenu du générique.
 * <p>
 * Format du fichier : une ligne de texte par ligne de générique, les lignes vides
 * créent un espacement. Une ligne commençant par {@code "# "} est un titre
 * (affiché en gras et plus grand).
 */
public record CreditsText(List<String> lines) {

    public static CreditsText load(Path file) throws VideoProcessingException {
        if (file == null || !Files.isRegularFile(file)) {
            throw new VideoProcessingException("Le fichier texte du générique est introuvable : " + file);
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (MalformedInputException e) {
            // fichier enregistré en Latin-1 / Windows-1252 (fréquent sous Windows)
            try {
                lines = Files.readAllLines(file, StandardCharsets.ISO_8859_1);
            } catch (IOException e2) {
                throw new VideoProcessingException("Impossible de lire le fichier texte : " + file, e2);
            }
        } catch (IOException e) {
            throw new VideoProcessingException("Impossible de lire le fichier texte : " + file, e);
        }
        // suppression des lignes vides en fin de fichier
        int end = lines.size();
        while (end > 0 && lines.get(end - 1).isBlank()) end--;
        lines = lines.subList(0, end).stream().map(String::stripTrailing).toList();
        if (lines.stream().allMatch(String::isBlank)) {
            throw new VideoProcessingException("Le fichier texte du générique est vide : " + file);
        }
        return new CreditsText(lines);
    }

    public static boolean isTitle(String line) {
        return line.startsWith("# ");
    }
}
