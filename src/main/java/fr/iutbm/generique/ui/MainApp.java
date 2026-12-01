package fr.iutbm.generique.ui;

import fr.iutbm.generique.engine.AudioMuxer;
import fr.iutbm.generique.engine.RenderSettings;
import fr.iutbm.generique.engine.ScrollMode;
import fr.iutbm.generique.engine.VideoInfo;
import fr.iutbm.generique.engine.VideoProcessingException;
import fr.iutbm.generique.engine.VideoProcessor;
import javafx.application.Application;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Separator;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.imgcodecs.Imgcodecs;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Interface graphique.
 * <p>
 * Le traitement (long) s'exécute dans un {@link Task} JavaFX sur un thread séparé :
 * la fenêtre reste réactive, la progression est liée à la {@link ProgressBar}
 * via {@code updateProgress/updateMessage}, et le bouton « Annuler » interrompt le moteur.
 */
public class MainApp extends Application {

    private static final double DEFAULT_SPEED = 80;
    private static final int DEFAULT_FONT_SIZE = 32;

    private Stage stage;

    private final TextField inputField = new TextField();
    private final TextField textField = new TextField();
    private final TextField outputField = new TextField();
    private final Label videoInfoLabel = new Label("Aucune vidéo sélectionnée");

    private final Slider speedSlider = new Slider(10, 400, DEFAULT_SPEED);
    private final Label speedLabel = new Label();
    private final Spinner<Integer> fontSizeSpinner = new Spinner<>(8, 200, DEFAULT_FONT_SIZE, 2);
    private final ComboBox<String> fontCombo = new ComboBox<>();
    private final ColorPicker colorPicker = new ColorPicker(Color.WHITE);
    private final RadioButton straightRadio = new RadioButton(ScrollMode.STRAIGHT.toString());
    private final RadioButton perspectiveRadio = new RadioButton(ScrollMode.PERSPECTIVE.toString());
    private final CheckBox keepAudioBox = new CheckBox("Conserver la bande son d'origine");

    private final Button runButton = new Button("Lancer le traitement");
    private final Button cancelButton = new Button("Annuler");
    private final ProgressBar progressBar = new ProgressBar(0);
    private final Label statusLabel = new Label("Prêt.");

    private final ImageView previewView = new ImageView();
    private final Slider previewSlider = new Slider(0, 1, 0.3);
    private final Button previewButton = new Button("Actualiser l'aperçu");

    private VBox form;
    private VideoProcessor currentProcessor;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        BorderPane root = new BorderPane();
        root.setPadding(new Insets(12));
        root.setLeft(buildForm());
        root.setCenter(buildPreview());
        root.setBottom(buildRunBar());

        stage.setTitle("Générique vidéo — que la programmation soit avec vous !");
        stage.setScene(new Scene(root, 1100, 640));
        stage.setMinWidth(900);
        stage.setMinHeight(560);
        stage.setOnCloseRequest(e -> {
            if (currentProcessor != null) currentProcessor.cancel();
        });
        stage.show();
    }

    // ------------------------------------------------------------------ construction de l'IHM

    private Node buildForm() {
        // --- Fichiers
        GridPane files = grid();
        inputField.setPromptText("Vidéo d'origine (.mp4, .avi, .mov…)");
        textField.setPromptText("Fichier texte du générique (.txt)");
        outputField.setPromptText("Vidéo à produire (.mp4 ou .avi)");
        files.addRow(0, new Label("Vidéo d'entrée"), inputField, browse(this::chooseInput));
        files.add(videoInfoLabel, 1, 1, 2, 1);
        videoInfoLabel.setStyle("-fx-text-fill: #666; -fx-font-size: 11px;");
        files.addRow(2, new Label("Texte du générique"), textField, browse(this::chooseText));
        files.addRow(3, new Label("Vidéo de sortie"), outputField, browse(this::chooseOutput));

        // --- Rendu
        GridPane render = grid();
        speedSlider.setShowTickMarks(true);
        speedSlider.setMajorTickUnit(100);
        speedLabel.textProperty().bind(speedSlider.valueProperty().asString("%.0f px/s"));
        speedLabel.setMinWidth(70);
        render.addRow(0, new Label("Vitesse de défilement"), speedSlider, speedLabel);

        fontSizeSpinner.setEditable(true);
        fontSizeSpinner.setPrefWidth(90);
        render.addRow(1, new Label("Taille de police"), fontSizeSpinner, new Label("px"));

        List<String> fonts = Arrays.asList(
                java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        fontCombo.getItems().setAll(fonts);
        fontCombo.setValue(fonts.contains("Helvetica Neue") ? "Helvetica Neue"
                : fonts.contains("Arial") ? "Arial" : "SansSerif");
        fontCombo.setMaxWidth(Double.MAX_VALUE);
        render.addRow(2, new Label("Police"), fontCombo);
        render.addRow(3, new Label("Couleur du texte"), colorPicker);

        ToggleGroup modeGroup = new ToggleGroup();
        straightRadio.setToggleGroup(modeGroup);
        perspectiveRadio.setToggleGroup(modeGroup);
        straightRadio.setSelected(true);
        render.addRow(4, new Label("Forme du générique"), new HBox(16, straightRadio, perspectiveRadio));

        boolean ffmpeg = AudioMuxer.findFfmpeg().isPresent();
        keepAudioBox.setSelected(ffmpeg);
        if (!ffmpeg) {
            keepAudioBox.setDisable(true);
            keepAudioBox.setText(keepAudioBox.getText() + " (ffmpeg introuvable)");
        }
        keepAudioBox.setTooltip(new Tooltip("La piste audio est recopiée avec ffmpeg après le traitement de l'image."));
        render.add(keepAudioBox, 0, 5, 3, 1);

        form = new VBox(10,
                titled("Fichiers", files),
                titled("Rendu", render));
        form.setPrefWidth(500);
        form.setPadding(new Insets(0, 12, 0, 0));
        return form;
    }

    private Node buildPreview() {
        previewView.setPreserveRatio(true);
        previewView.setSmooth(true);
        StackPane screen = new StackPane(previewView, new Label("Aucun aperçu"));
        screen.getChildren().get(1).visibleProperty().bind(previewView.imageProperty().isNull());
        screen.setStyle("-fx-background-color: #111; -fx-background-radius: 4;");
        screen.getChildren().get(1).setStyle("-fx-text-fill: #888;");
        screen.setMinSize(200, 150);
        previewView.fitWidthProperty().bind(screen.widthProperty().subtract(8));
        previewView.fitHeightProperty().bind(screen.heightProperty().subtract(8));
        VBox.setVgrow(screen, Priority.ALWAYS);

        previewSlider.setTooltip(new Tooltip("Position dans le défilement : début → fin du générique"));
        HBox.setHgrow(previewSlider, Priority.ALWAYS);
        previewButton.setOnAction(e -> refreshPreview());
        previewSlider.valueChangingProperty().addListener((o, was, now) -> { if (!now) refreshPreview(); });
        HBox controls = new HBox(8, new Label("Position"), previewSlider, previewButton);
        controls.setAlignment(Pos.CENTER_LEFT);

        Label title = new Label("Aperçu");
        title.setStyle("-fx-font-weight: bold;");
        return new VBox(8, title, screen, controls);
    }

    private Node buildRunBar() {
        runButton.setDefaultButton(true);
        runButton.setOnAction(e -> runProcessing());
        cancelButton.setDisable(true);
        cancelButton.setOnAction(e -> {
            if (currentProcessor != null) currentProcessor.cancel();
            statusLabel.setText("Annulation…");
        });
        progressBar.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(progressBar, Priority.ALWAYS);
        HBox bar = new HBox(10, runButton, cancelButton, progressBar);
        bar.setAlignment(Pos.CENTER_LEFT);
        VBox box = new VBox(6, new Separator(), bar, statusLabel);
        box.setPadding(new Insets(10, 0, 0, 0));
        return box;
    }

    private static GridPane grid() {
        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(8);
        ColumnConstraints c0 = new ColumnConstraints();
        c0.setMinWidth(140);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setHgrow(Priority.ALWAYS);
        g.getColumnConstraints().addAll(c0, c1, new ColumnConstraints());
        return g;
    }

    private static TitledPane titled(String title, Node content) {
        TitledPane p = new TitledPane(title, content);
        p.setCollapsible(false);
        return p;
    }

    private static Button browse(Runnable action) {
        Button b = new Button("Parcourir…");
        b.setOnAction(e -> action.run());
        return b;
    }

    // ------------------------------------------------------------------ choix des fichiers

    private void chooseInput() {
        FileChooser fc = chooser("Choisir la vidéo d'entrée", inputField);
        fc.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Vidéos", "*.mp4", "*.avi", "*.mov", "*.mkv", "*.m4v", "*.webm"),
                new FileChooser.ExtensionFilter("Tous les fichiers", "*.*"));
        File f = fc.showOpenDialog(stage);
        if (f == null) return;
        inputField.setText(f.getAbsolutePath());
        if (outputField.getText().isBlank()) {
            String name = f.getName().replaceFirst("\\.[^.]+$", "");
            outputField.setText(new File(f.getParentFile(), name + "-generique.mp4").getAbsolutePath());
        }
        loadVideoInfo(f.toPath());
    }

    private void chooseText() {
        FileChooser fc = chooser("Choisir le fichier du générique", textField);
        fc.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Texte", "*.txt"),
                new FileChooser.ExtensionFilter("Tous les fichiers", "*.*"));
        File f = fc.showOpenDialog(stage);
        if (f != null) {
            textField.setText(f.getAbsolutePath());
            refreshPreview();
        }
    }

    private void chooseOutput() {
        FileChooser fc = chooser("Enregistrer la vidéo produite", outputField);
        fc.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("MP4", "*.mp4"),
                new FileChooser.ExtensionFilter("AVI (MJPEG)", "*.avi"));
        File f = fc.showSaveDialog(stage);
        if (f == null) return;
        String path = f.getAbsolutePath();
        if (!path.toLowerCase().matches(".*\\.(mp4|avi)$")) {
            path += fc.getSelectedExtensionFilter() != null
                    && fc.getSelectedExtensionFilter().getDescription().startsWith("AVI") ? ".avi" : ".mp4";
        }
        outputField.setText(path);
    }

    /** Ouvre le sélecteur dans le dossier du fichier déjà saisi (ou de la vidéo d'entrée). */
    private FileChooser chooser(String title, TextField current) {
        FileChooser fc = new FileChooser();
        fc.setTitle(title);
        for (String candidate : List.of(current.getText(), inputField.getText())) {
            if (!candidate.isBlank()) {
                File parent = new File(candidate).getParentFile();
                if (parent != null && parent.isDirectory()) {
                    fc.setInitialDirectory(parent);
                    if (current == outputField) fc.setInitialFileName(new File(candidate).getName());
                    break;
                }
            }
        }
        return fc;
    }

    private void loadVideoInfo(Path video) {
        videoInfoLabel.setText("Analyse de la vidéo…");
        Task<VideoInfo> task = new Task<>() {
            @Override
            protected VideoInfo call() throws Exception {
                return VideoProcessor.probe(video);
            }
        };
        task.setOnSucceeded(e -> {
            videoInfoLabel.setText(task.getValue().toString());
            refreshPreview();
        });
        task.setOnFailed(e -> videoInfoLabel.setText("⚠ " + task.getException().getMessage()));
        start(task);
    }

    // ------------------------------------------------------------------ actions

    /** Lit le formulaire ; affiche un message et renvoie null si un champ est invalide. */
    private RenderSettings readSettings(boolean needOutput, boolean showErrors) {
        String error = null;
        if (inputField.getText().isBlank()) error = "Choisissez une vidéo d'entrée.";
        else if (!Files.isRegularFile(Path.of(inputField.getText()))) error = "La vidéo d'entrée n'existe pas.";
        else if (textField.getText().isBlank()) error = "Choisissez le fichier texte du générique.";
        else if (!Files.isRegularFile(Path.of(textField.getText()))) error = "Le fichier texte n'existe pas.";
        else if (needOutput && outputField.getText().isBlank()) error = "Choisissez le fichier de sortie.";
        if (error != null) {
            if (showErrors) alert(Alert.AlertType.WARNING, "Paramètres incomplets", error);
            return null;
        }
        Color c = colorPicker.getValue();
        java.awt.Color awt = new java.awt.Color((float) c.getRed(), (float) c.getGreen(), (float) c.getBlue());
        Path out = outputField.getText().isBlank() ? null : Path.of(outputField.getText());
        return new RenderSettings(Path.of(inputField.getText()), Path.of(textField.getText()), out,
                speedSlider.getValue(), fontSizeSpinner.getValue(), fontCombo.getValue(), awt,
                perspectiveRadio.isSelected() ? ScrollMode.PERSPECTIVE : ScrollMode.STRAIGHT,
                keepAudioBox.isSelected() && !keepAudioBox.isDisabled());
    }

    private void refreshPreview() {
        RenderSettings s = readSettings(false, false);
        if (s == null) return;
        double pos = previewSlider.getValue();
        Task<Image> task = new Task<>() {
            @Override
            protected Image call() throws Exception {
                Mat frame = VideoProcessor.preview(s, pos);
                MatOfByte png = new MatOfByte();
                Imgcodecs.imencode(".png", frame, png);
                frame.release();
                return new Image(new ByteArrayInputStream(png.toArray()));
            }
        };
        previewButton.setDisable(true);
        task.setOnSucceeded(e -> {
            previewView.setImage(task.getValue());
            previewButton.setDisable(false);
        });
        task.setOnFailed(e -> {
            previewButton.setDisable(false);
            statusLabel.setText("Aperçu impossible : " + task.getException().getMessage());
        });
        start(task);
    }

    private void runProcessing() {
        RenderSettings s = readSettings(true, true);
        if (s == null) return;
        if (Files.exists(s.outputVideo())) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Le fichier « " + s.outputVideo().getFileName() + " » existe déjà. Le remplacer ?");
            confirm.setHeaderText(null);
            confirm.initOwner(stage);
            if (confirm.showAndWait().filter(b -> b.getButtonData().isDefaultButton()).isEmpty()) return;
        }

        VideoProcessor processor = new VideoProcessor();
        currentProcessor = processor;
        Task<String> task = new Task<>() {
            @Override
            protected String call() throws Exception {
                // appelé hors du thread JavaFX : updateProgress/updateMessage sont thread-safe
                return processor.process(s, (fraction, message) -> {
                    updateProgress(fraction < 0 ? -1 : fraction, 1);
                    updateMessage(message);
                });
            }
        };

        progressBar.progressProperty().bind(task.progressProperty());
        statusLabel.textProperty().bind(task.messageProperty());
        setRunning(true);

        task.setOnSucceeded(e -> {
            finish();
            progressBar.setProgress(1);
            statusLabel.setText("Vidéo créée : " + s.outputVideo());
            String warning = task.getValue();
            if (warning != null) alert(Alert.AlertType.WARNING, "Traitement terminé avec avertissement", warning);
            else alert(Alert.AlertType.INFORMATION, "Traitement terminé", "La vidéo a été créée :\n" + s.outputVideo());
        });
        task.setOnFailed(e -> {
            finish();
            progressBar.setProgress(0);
            Throwable ex = task.getException();
            String msg = ex instanceof VideoProcessingException ? ex.getMessage()
                    : "Erreur inattendue : " + ex;
            statusLabel.setText(msg);
            if (!"Traitement annulé.".equals(msg)) alert(Alert.AlertType.ERROR, "Échec du traitement", msg);
        });
        start(task);
    }

    private void finish() {
        progressBar.progressProperty().unbind();
        statusLabel.textProperty().unbind();
        currentProcessor = null;
        setRunning(false);
    }

    private void setRunning(boolean running) {
        form.setDisable(running);
        runButton.setDisable(running);
        previewButton.setDisable(running);
        previewSlider.setDisable(running);
        cancelButton.setDisable(!running);
    }

    private static void start(Task<?> task) {
        Thread t = new Thread(task, "traitement-video");
        t.setDaemon(true);
        t.start();
    }

    private void alert(Alert.AlertType type, String header, String message) {
        Alert a = new Alert(type, message);
        a.setHeaderText(header);
        a.initOwner(stage);
        a.getDialogPane().setMinWidth(420);
        a.show();
    }
}
