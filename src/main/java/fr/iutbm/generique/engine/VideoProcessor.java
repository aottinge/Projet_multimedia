package fr.iutbm.generique.engine;

import nu.pattern.OpenCV;
import org.opencv.core.Mat;
import org.opencv.core.Size;
import org.opencv.videoio.VideoCapture;
import org.opencv.videoio.VideoWriter;
import org.opencv.videoio.Videoio;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * Moteur de traitement : lit la vidéo image par image, incruste le générique sur la
 * fin de la vidéo et écrit le résultat.
 * <p>
 * Calcul de la position : le générique (hauteur {@code T}) doit traverser toute
 * l'image (hauteur {@code H}) à la vitesse {@code v} (px/s), soit une durée
 * {@code D = (H + T) / v}. Il démarre à {@code t0 = durée_vidéo - D} et, à l'instant
 * {@code t}, son bord haut est à l'ordonnée {@code y(t) = H - v (t - t0)}.
 * Si la vidéo est plus courte que {@code D}, le générique démarre dès le début.
 */
public class VideoProcessor {

    private static boolean openCvLoaded;

    private volatile boolean cancelled;

    /** Charge les bibliothèques natives OpenCV (une seule fois). */
    public static synchronized void loadOpenCv() {
        if (!openCvLoaded) {
            OpenCV.loadLocally();
            openCvLoaded = true;
        }
    }

    /** Demande l'arrêt du traitement en cours (pris en compte à l'image suivante). */
    public void cancel() {
        cancelled = true;
    }

    // ------------------------------------------------------------------ lecture

    /** Ouvre la vidéo et lit ses caractéristiques. */
    public static VideoInfo probe(Path video) throws VideoProcessingException {
        loadOpenCv();
        VideoCapture cap = open(video);
        try {
            return readInfo(cap, video);
        } finally {
            cap.release();
        }
    }

    private static VideoCapture open(Path video) throws VideoProcessingException {
        if (video == null || !Files.isRegularFile(video)) {
            throw new VideoProcessingException("La vidéo d'entrée est introuvable : " + video);
        }
        VideoCapture cap = new VideoCapture(video.toAbsolutePath().toString());
        if (!cap.isOpened()) {
            cap.release();
            throw new VideoProcessingException(
                    "Impossible de lire la vidéo (format non reconnu ou fichier endommagé) : " + video.getFileName());
        }
        return cap;
    }

    private static VideoInfo readInfo(VideoCapture cap, Path video) throws VideoProcessingException {
        int w = (int) cap.get(Videoio.CAP_PROP_FRAME_WIDTH);
        int h = (int) cap.get(Videoio.CAP_PROP_FRAME_HEIGHT);
        double fps = cap.get(Videoio.CAP_PROP_FPS);
        int count = (int) cap.get(Videoio.CAP_PROP_FRAME_COUNT);
        if (w <= 0 || h <= 0) {
            throw new VideoProcessingException("La vidéo ne contient pas d'image exploitable : " + video.getFileName());
        }
        if (!(fps > 0) || fps > 1000) fps = 25; // valeur par défaut si l'en-tête est incomplet
        if (count <= 0) count = countFrames(video);
        if (count <= 0) {
            throw new VideoProcessingException("La vidéo ne contient aucune image : " + video.getFileName());
        }
        return new VideoInfo(w, h, fps, count);
    }

    /** Certains conteneurs n'indiquent pas le nombre d'images : on les compte. */
    private static int countFrames(Path video) {
        VideoCapture cap = new VideoCapture(video.toAbsolutePath().toString());
        int n = 0;
        while (cap.grab()) n++;
        cap.release();
        return n;
    }

    // ------------------------------------------------------------------ timing

    /** Planning du générique pour une vidéo et un rendu donnés. */
    public record Timeline(double startTime, double scrollDuration, boolean truncated) {
        /** Ordonnée du haut du générique à l'instant t (s). */
        public double topAt(double t, int frameHeight, double speed) {
            return frameHeight - speed * (t - startTime);
        }
    }

    static Timeline timeline(VideoInfo info, int creditsHeight, double speed) {
        double needed = (info.height() + creditsHeight) / speed;
        double duration = info.durationSeconds();
        if (needed <= duration) {
            return new Timeline(duration - needed, needed, false);
        }
        return new Timeline(0, needed, true);
    }

    // ------------------------------------------------------------------ traitement

    /**
     * Traitement complet. Bloquant : à appeler hors du thread JavaFX.
     *
     * @return un éventuel avertissement à afficher (sinon {@code null})
     */
    public String process(RenderSettings s, ProgressListener listener) throws VideoProcessingException {
        loadOpenCv();
        cancelled = false;
        if (listener == null) listener = ProgressListener.NONE;
        StringBuilder warnings = new StringBuilder();

        listener.onProgress(-1, "Lecture du fichier texte…");
        CreditsText text = CreditsText.load(s.creditsFile());
        checkOutput(s);

        listener.onProgress(-1, "Ouverture de la vidéo…");
        VideoCapture cap = open(s.inputVideo());
        VideoInfo info = readInfo(cap, s.inputVideo());

        Mat credits = CreditsRenderer.render(text, info.width(), s.fontFamily(), s.fontSize(), s.textColor());
        Timeline tl = timeline(info, credits.rows(), s.speed());
        if (tl.truncated()) {
            warnings.append(String.format(Locale.FRANCE,
                    "La vidéo (%.1f s) est trop courte pour faire défiler tout le générique (%.1f s nécessaires) : "
                            + "il sera coupé. Augmentez la vitesse ou réduisez la police.%n",
                    info.durationSeconds(), tl.scrollDuration()));
        }

        // Avec bande son : OpenCV écrit d'abord une vidéo temporaire muette.
        Optional<Path> ffmpeg = s.keepAudio() ? AudioMuxer.findFfmpeg() : Optional.empty();
        if (s.keepAudio() && ffmpeg.isEmpty()) {
            warnings.append("ffmpeg est introuvable : la vidéo est produite sans bande son.\n");
        }
        Path target = s.outputVideo().toAbsolutePath();
        Path videoFile = ffmpeg.isPresent() ? tempSibling(target) : target;

        VideoWriter writer = openWriter(videoFile, info);
        Mat frame = new Mat();
        int index = 0;
        try (CreditsCompositor compositor = new CreditsCompositor(credits, info.width(), info.height(), s.mode())) {
            int firstCreditFrame = (int) Math.floor(tl.startTime() * info.fps());
            while (cap.read(frame)) {
                if (cancelled) {
                    throw new VideoProcessingException("Traitement annulé.");
                }
                if (frame.cols() != info.width() || frame.rows() != info.height()) {
                    continue; // image corrompue : ignorée
                }
                if (index >= firstCreditFrame) {
                    double t = index / info.fps();
                    compositor.apply(frame, tl.topAt(t, info.height(), s.speed()));
                }
                writer.write(frame);
                index++;
                if (index % 5 == 0) {
                    listener.onProgress(Math.min(1.0, (double) index / info.frameCount()),
                            String.format("Image %d / %d", index, info.frameCount()));
                }
            }
        } catch (VideoProcessingException e) {
            writer.release();
            deleteQuietly(videoFile);
            throw e;
        } catch (RuntimeException e) { // erreur interne OpenCV (CvException...)
            writer.release();
            deleteQuietly(videoFile);
            throw new VideoProcessingException("Erreur pendant le traitement de l'image " + index + " : " + e.getMessage(), e);
        } finally {
            writer.release();
            cap.release();
            frame.release();
            credits.release();
        }
        if (index == 0) {
            deleteQuietly(videoFile);
            throw new VideoProcessingException("Aucune image n'a pu être lue dans la vidéo.");
        }

        if (ffmpeg.isPresent()) {
            listener.onProgress(-1, "Ajout de la bande son (ffmpeg)…");
            try {
                AudioMuxer.mux(ffmpeg.get(), videoFile, s.inputVideo().toAbsolutePath(), target);
            } catch (VideoProcessingException e) {
                // on conserve tout de même la vidéo muette
                moveQuietly(videoFile, target);
                warnings.append(e.getMessage()).append("\nLa vidéo a été produite sans bande son.\n");
            } finally {
                deleteQuietly(videoFile);
            }
        }
        listener.onProgress(1, "Terminé : " + index + " images écrites.");
        return warnings.isEmpty() ? null : warnings.toString().strip();
    }

    /**
     * Rend une seule image d'aperçu.
     *
     * @param position position dans le défilement, de 0 (début du générique) à 1 (fin)
     * @return image BGR
     */
    public static Mat preview(RenderSettings s, double position) throws VideoProcessingException {
        loadOpenCv();
        CreditsText text = CreditsText.load(s.creditsFile());
        VideoCapture cap = open(s.inputVideo());
        Mat credits = null;
        try {
            VideoInfo info = readInfo(cap, s.inputVideo());
            credits = CreditsRenderer.render(text, info.width(), s.fontFamily(), s.fontSize(), s.textColor());
            Timeline tl = timeline(info, credits.rows(), s.speed());
            double t = tl.startTime() + position * tl.scrollDuration();
            int idx = (int) Math.min(info.frameCount() - 1, Math.max(0, Math.round(t * info.fps())));
            cap.set(Videoio.CAP_PROP_POS_FRAMES, idx);
            Mat frame = new Mat();
            if (!cap.read(frame) || frame.empty()) {
                frame = Mat.zeros(info.height(), info.width(), org.opencv.core.CvType.CV_8UC3);
            }
            try (CreditsCompositor c = new CreditsCompositor(credits, info.width(), info.height(), s.mode())) {
                c.apply(frame, tl.topAt(t, info.height(), s.speed()));
            }
            return frame;
        } finally {
            cap.release();
            if (credits != null) credits.release();
        }
    }

    // ------------------------------------------------------------------ écriture

    private static void checkOutput(RenderSettings s) throws VideoProcessingException {
        Path out = s.outputVideo();
        if (out == null) throw new VideoProcessingException("Aucun fichier de sortie n'a été choisi.");
        out = out.toAbsolutePath();
        if (s.inputVideo() != null && out.equals(s.inputVideo().toAbsolutePath())) {
            throw new VideoProcessingException("Le fichier de sortie doit être différent de la vidéo d'entrée.");
        }
        String ext = extension(out);
        if (!ext.equals("mp4") && !ext.equals("avi")) {
            throw new VideoProcessingException("Format de sortie non pris en charge (." + ext + ") : utilisez .mp4 ou .avi.");
        }
        Path dir = out.getParent();
        if (dir == null || !Files.isDirectory(dir) || !Files.isWritable(dir)) {
            throw new VideoProcessingException("Impossible de créer le fichier de sortie dans le dossier : " + dir);
        }
    }

    private static VideoWriter openWriter(Path file, VideoInfo info) throws VideoProcessingException {
        boolean avi = extension(file).equals("avi");
        // .avi : encodeur MJPEG intégré à OpenCV (toujours disponible) ; .mp4 : H.264 puis MPEG-4
        String[] codecs = avi ? new String[]{"MJPG"} : new String[]{"avc1", "mp4v"};
        int api = avi ? Videoio.CAP_OPENCV_MJPEG : Videoio.CAP_ANY;
        Size size = new Size(info.width(), info.height());
        for (String c : codecs) {
            VideoWriter w = new VideoWriter(file.toString(), api,
                    VideoWriter.fourcc(c.charAt(0), c.charAt(1), c.charAt(2), c.charAt(3)), info.fps(), size, true);
            if (w.isOpened()) return w;
            w.release();
        }
        throw new VideoProcessingException("Aucun codec vidéo disponible pour écrire " + file.getFileName()
                + " (essayés : " + String.join(", ", codecs) + "). Essayez l'autre format (.mp4 / .avi).");
    }

    private static String extension(Path p) {
        String n = p.getFileName().toString();
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    private static Path tempSibling(Path target) {
        String n = target.getFileName().toString();
        int i = n.lastIndexOf('.');
        return target.resolveSibling(n.substring(0, i) + ".tmp-sans-audio" + n.substring(i));
    }

    private static void deleteQuietly(Path p) {
        try {
            Files.deleteIfExists(p);
        } catch (IOException ignored) { }
    }

    private static void moveQuietly(Path from, Path to) {
        try {
            Files.move(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) { }
    }
}
