package fr.iutbm.generique.engine;

import org.opencv.core.CvType;
import org.opencv.core.Mat;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;

/**
 * Dessine le générique complet, une seule fois, dans une grande image transparente.
 * <p>
 * Le texte est rendu avec Java2D (anticrénelage, polices système, accents...), ce qui
 * donne un résultat bien plus propre que {@code Imgproc.putText}. L'image est ensuite
 * convertie en {@link Mat} OpenCV 4 canaux (BGRA) : le canal alpha sert au mélange
 * avec la vidéo.
 */
public final class CreditsRenderer {

    /** Facteur de taille des titres (lignes commençant par "# "). */
    private static final double TITLE_SCALE = 1.3;
    /** Interligne, en proportion de la hauteur de police. */
    private static final double LINE_SPACING = 1.35;
    /** Couleur de l'ombre portée (noir semi-transparent). */
    private static final Color SHADOW = new Color(0, 0, 0, 160);

    private CreditsRenderer() { }

    /**
     * @param text  contenu du générique
     * @param width largeur de l'image produite (= largeur de la vidéo)
     * @return Mat CV_8UC4 (BGRA) de largeur {@code width}, hauteur = hauteur du texte
     */
    public static Mat render(CreditsText text, int width, String fontFamily, int fontSize, Color color) {
        Font normal = new Font(fontFamily, Font.PLAIN, fontSize);
        Font title = new Font(fontFamily, Font.BOLD, (int) Math.round(fontSize * TITLE_SCALE));

        // 1re passe : mesure de la hauteur totale
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_4BYTE_ABGR);
        Graphics2D pg = probe.createGraphics();
        FontMetrics fmNormal = pg.getFontMetrics(normal);
        FontMetrics fmTitle = pg.getFontMetrics(title);
        pg.dispose();

        int height = 0;
        for (String line : text.lines()) {
            height += lineHeight(CreditsText.isTitle(line) ? fmTitle : fmNormal);
        }
        height = Math.max(height, 1);

        // 2e passe : dessin
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_4BYTE_ABGR);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setColor(color);

        int y = 0;
        for (String line : text.lines()) {
            boolean isTitle = CreditsText.isTitle(line);
            String content = isTitle ? line.substring(2).strip() : line.strip();
            FontMetrics fm = isTitle ? fmTitle : fmNormal;
            int lh = lineHeight(fm);
            if (!content.isEmpty()) {
                g.setFont(isTitle ? title : normal);
                int x = (width - fm.stringWidth(content)) / 2;          // centrage horizontal
                int baseline = y + (lh - fm.getHeight()) / 2 + fm.getAscent();
                // ombre portée : garde le texte lisible sur un fond clair
                int off = Math.max(1, fm.getHeight() / 18);
                g.setColor(SHADOW);
                g.drawString(content, x + off, baseline + off);
                g.setColor(color);
                g.drawString(content, x, baseline);
            }
            y += lh;
        }
        g.dispose();
        return toBgraMat(img);
    }

    private static int lineHeight(FontMetrics fm) {
        return (int) Math.ceil(fm.getHeight() * LINE_SPACING);
    }

    /** Conversion BufferedImage TYPE_4BYTE_ABGR (octets A,B,G,R) vers Mat BGRA. */
    static Mat toBgraMat(BufferedImage img) {
        byte[] abgr = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
        byte[] bgra = new byte[abgr.length];
        for (int i = 0; i < abgr.length; i += 4) {
            bgra[i] = abgr[i + 1];     // B
            bgra[i + 1] = abgr[i + 2]; // G
            bgra[i + 2] = abgr[i + 3]; // R
            bgra[i + 3] = abgr[i];     // A
        }
        Mat mat = new Mat(img.getHeight(), img.getWidth(), CvType.CV_8UC4);
        mat.put(0, 0, bgra);
        return mat;
    }
}
