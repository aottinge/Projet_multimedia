package fr.iutbm.generique.engine;

/** Caractéristiques d'une vidéo lues avec OpenCV. */
public record VideoInfo(int width, int height, double fps, int frameCount) {

    /** Durée en secondes (approximative si le nombre de frames n'est pas fiable). */
    public double durationSeconds() {
        return fps > 0 ? frameCount / fps : 0;
    }

    @Override
    public String toString() {
        return String.format("%dx%d, %.2f i/s, %d images (%.1f s)",
                width, height, fps, frameCount, durationSeconds());
    }
}
