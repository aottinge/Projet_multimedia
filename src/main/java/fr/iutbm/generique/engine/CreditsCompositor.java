package fr.iutbm.generique.engine;

import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.MatOfPoint2f;
import org.opencv.core.Point;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;

import java.util.ArrayList;
import java.util.List;

/**
 * Incruste le générique (Mat BGRA pré-rendu) dans une image de la vidéo.
 * <p>
 * Pour chaque image : on recopie dans un calque transparent de la taille de la vidéo
 * la bande du générique visible à cet instant, on applique éventuellement la
 * déformation en perspective, puis on mélange le calque avec l'image selon son alpha :
 * {@code résultat = image + (texte - image) * alpha}.
 * <p>
 * Les Mat de travail sont réutilisées d'une image à l'autre pour éviter les allocations.
 */
public final class CreditsCompositor implements AutoCloseable {

    // --- Réglages de l'effet de perspective (paramétrables dans le code) ---
    /** Largeur du bord haut du trapèze, en proportion de la largeur de l'image. */
    static final double PERSPECTIVE_TOP_WIDTH = 0.30;
    /** Position verticale du bord haut du trapèze (0 = haut de l'image). */
    static final double PERSPECTIVE_TOP_Y = 0.05;
    /** Hauteur (en proportion) de la zone de fondu vers le haut, où le texte s'efface. */
    static final double PERSPECTIVE_FADE = 0.35;

    private final int width;
    private final int height;
    private final Mat credits;
    private final ScrollMode mode;

    private final Mat layer;
    private final Mat warped = new Mat();
    private final Mat perspective;
    private final Mat fadeMask;

    private final Mat frameF = new Mat();
    private final Mat overlayF = new Mat();
    private final Mat alphaF = new Mat();
    private final Mat alpha3 = new Mat();
    private final Mat overlayBgr = new Mat();
    private final Mat diff = new Mat();

    public CreditsCompositor(Mat credits, int width, int height, ScrollMode mode) {
        this.credits = credits;
        this.width = width;
        this.height = height;
        this.mode = mode;
        this.layer = new Mat(height, width, CvType.CV_8UC4);
        if (mode == ScrollMode.PERSPECTIVE) {
            perspective = buildPerspectiveMatrix(width, height);
            fadeMask = buildFadeMask(width, height);
        } else {
            perspective = null;
            fadeMask = null;
        }
    }

    /**
     * Incruste le générique dans {@code frame} (BGR, modifiée sur place).
     *
     * @param top ordonnée, dans l'image, du haut du générique (peut être négative)
     */
    public void apply(Mat frame, double top) {
        int y = (int) Math.round(top);
        int srcTop = Math.max(0, -y);
        int dstTop = Math.max(0, y);
        int rows = Math.min(height - dstTop, credits.rows() - srcTop);
        if (rows <= 0) {
            return; // générique entièrement hors champ
        }

        layer.setTo(Scalar.all(0));
        credits.submat(srcTop, srcTop + rows, 0, width)
               .copyTo(layer.submat(dstTop, dstTop + rows, 0, width));

        Mat source = layer;
        if (mode == ScrollMode.PERSPECTIVE) {
            Imgproc.warpPerspective(layer, warped, perspective, new Size(width, height),
                    Imgproc.INTER_LINEAR, Core.BORDER_CONSTANT, Scalar.all(0));
            source = warped;
        }
        blend(frame, source);
    }

    /** Mélange alpha du calque BGRA {@code overlay} dans l'image BGR {@code frame}. */
    private void blend(Mat frame, Mat overlay) {
        List<Mat> ch = new ArrayList<>(4);
        Core.split(overlay, ch);
        Core.merge(ch.subList(0, 3), overlayBgr);
        ch.get(3).convertTo(alphaF, CvType.CV_32F, 1.0 / 255.0);
        if (fadeMask != null) {
            Core.multiply(alphaF, fadeMask, alphaF);
        }
        Core.merge(List.of(alphaF, alphaF, alphaF), alpha3);

        frame.convertTo(frameF, CvType.CV_32FC3);
        overlayBgr.convertTo(overlayF, CvType.CV_32FC3);
        Core.subtract(overlayF, frameF, diff);
        Core.multiply(diff, alpha3, diff);
        Core.add(frameF, diff, frameF);
        frameF.convertTo(frame, CvType.CV_8UC3);
        ch.forEach(Mat::release);
    }

    /**
     * Rectangle de l'image -> trapèze : le bas garde toute la largeur, le haut est
     * rétréci et centré. Le texte qui monte semble ainsi s'éloigner du spectateur.
     */
    private static Mat buildPerspectiveMatrix(int w, int h) {
        double topHalf = w * PERSPECTIVE_TOP_WIDTH / 2.0;
        double topY = h * PERSPECTIVE_TOP_Y;
        MatOfPoint2f src = new MatOfPoint2f(
                new Point(0, 0), new Point(w, 0), new Point(w, h), new Point(0, h));
        MatOfPoint2f dst = new MatOfPoint2f(
                new Point(w / 2.0 - topHalf, topY), new Point(w / 2.0 + topHalf, topY),
                new Point(w, h), new Point(0, h));
        return Imgproc.getPerspectiveTransform(src, dst);
    }

    /** Masque CV_32F : 0 tout en haut, 1 en dessous de la zone de fondu. */
    private static Mat buildFadeMask(int w, int h) {
        Mat mask = new Mat(h, w, CvType.CV_32F);
        double start = h * PERSPECTIVE_TOP_Y;
        double end = start + h * PERSPECTIVE_FADE;
        float[] row = new float[w];
        for (int y = 0; y < h; y++) {
            float v = (float) Math.min(1.0, Math.max(0.0, (y - start) / (end - start)));
            java.util.Arrays.fill(row, v);
            mask.put(y, 0, row);
        }
        return mask;
    }

    @Override
    public void close() {
        for (Mat m : new Mat[]{layer, warped, perspective, fadeMask, frameF, overlayF,
                alphaF, alpha3, overlayBgr, diff}) {
            if (m != null) m.release();
        }
    }
}
