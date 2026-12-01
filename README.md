# Générique vidéo — que la programmation soit avec vous !

Application Java (JavaFX + OpenCV) qui incruste un générique défilant sur la fin d'une vidéo.

## Lancer

```bash
mvn javafx:run                       # interface graphique
mvn exec:java -Dexec.args="samples/test-audio.mp4 samples/generique1.txt sortie.mp4 80 32 droit audio"
```

Dans IntelliJ : ouvrir `pom.xml` comme projet Maven, puis lancer `fr.iutbm.generique.ui.Launcher`.
ffmpeg (optionnel) sert à recopier la bande son : `brew install ffmpeg`.

## Organisation

| Classe | Rôle |
|---|---|
| `engine.VideoProcessor` | boucle image par image (`VideoCapture` → incrustation → `VideoWriter`), calcul du timing, erreurs, annulation, aperçu |
| `engine.CreditsText` | lecture du fichier texte (UTF-8, repli Latin-1) |
| `engine.CreditsRenderer` | rendu Java2D du générique complet en une image BGRA (anticrénelage, ombre) |
| `engine.CreditsCompositor` | découpe de la bande visible, perspective (`getPerspectiveTransform` / `warpPerspective`), mélange alpha |
| `engine.AudioMuxer` | recopie de l'audio avec ffmpeg (`-map 1:a?`) |
| `engine.RenderSettings`, `VideoInfo`, `ScrollMode` | données |
| `ui.MainApp` | interface JavaFX ; le traitement tourne dans un `Task` sur un thread séparé |

## Principe du défilement

Vitesse `v` en px/s, hauteur d'image `H`, hauteur du générique `T`.
Durée du défilement `D = (H + T) / v`, début `t0 = durée - D` (ou 0 si la vidéo est trop courte, avec un avertissement).
À l'instant `t`, le haut du générique est à `y(t) = H - v·(t - t0)`.

## Format du fichier texte

Une ligne par ligne de générique, lignes vides = espacement, `# Titre` = ligne de titre (gras, plus grande).
Exemples : `samples/generique1.txt`, `samples/generique2.txt`.
