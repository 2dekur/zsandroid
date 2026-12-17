# Zsound Android

Client musical Android natif en **Kotlin + Jetpack Compose (Material 3)**, architecture MVVM + Coroutines/Flow.

## Fonctionnalités
- **Thèmes AMOLED (`#000000`) & Zsound Bleu (`#060B19`)** avec barre de navigation et mini-lecteur flottants translucides (`RenderEffect` sur Android 12+ et fallback surface verre en dessous).
- **Audio Media3 / ExoPlayer** : lecture en arrière-plan (`MediaSessionService`), contrôles notification et écran verrouillé, crossfade fluide, normalisation du volume, vitesse de lecture et paroles synchronisées.
- **Ergonomie soignée** : mini-lecteur ouvrant uniquement le lecteur plein écran, sélecteur multi-artistes façon Spotify dans le lecteur plein écran, auto-focus + clavier sur re-clic de l'onglet Recherche, cartes éditoriales avec badge `Z`.
- **Recommandations locales persistantes** (`RecommendationEngine` dans `library.json` + `DataStore`) : pondération récence (`+3` like, `+2` écoute complète, `-2` skip `< 30 s`) et Mix intelligents 60/40 sans répétition.

## Build & Releases
Le workflow [android.yml](.github/workflows/android.yml) exécute `testDebugUnitTest` puis compile et publie `Zsound-android.apk` sur GitHub Releases à chaque tag `v*` ou lancement manuel.
