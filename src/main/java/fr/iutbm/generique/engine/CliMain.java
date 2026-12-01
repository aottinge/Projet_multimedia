package fr.iutbm.generique.engine;

import java.awt.Color;
import java.nio.file.Path;

/**
 * Lancement du moteur sans interface (tests rapides) :
 * <pre>CliMain entree.mp4 generique.txt sortie.mp4 [vitesse px/s] [taille] [droit|perspective] [audio|muet]</pre>
 */
public final class CliMain {
    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        if (args.length < 3) {
            System.err.println("Usage : CliMain entree.mp4 generique.txt sortie.mp4 [vitesse] [taille] [droit|perspective] [audio|muet]");
            System.exit(2);
        }
        double speed = args.length > 3 ? Double.parseDouble(args[3]) : 80;
        int size = args.length > 4 ? Integer.parseInt(args[4]) : 32;
        ScrollMode mode = args.length > 5 && args[5].startsWith("p") ? ScrollMode.PERSPECTIVE : ScrollMode.STRAIGHT;
        boolean audio = args.length <= 6 || !args[6].equals("muet");
        RenderSettings s = new RenderSettings(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]),
                speed, size, "SansSerif", Color.WHITE, mode, audio);
        try {
            String warn = new VideoProcessor().process(s, (f, m) -> System.out.printf("\r%5.1f %% %s   ", Math.max(0, f) * 100, m));
            System.out.println();
            if (warn != null) System.out.println("Attention : " + warn);
        } catch (VideoProcessingException e) {
            System.err.println("\nErreur : " + e.getMessage());
            System.exit(1);
        }
    }
}
