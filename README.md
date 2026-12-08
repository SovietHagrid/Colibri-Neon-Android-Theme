<div align="center">

# Colibri Neon

**Un launcher Android néon, rétro-futuriste, sans AndroidX ni Gradle.**

Palette nuit / cyan / rose / or · polices pixel · fond étoilé animé · mode bureau pour tablettes

![Licence MIT](https://img.shields.io/badge/licence-MIT-00f5ff?style=flat-square)
![Android 6.0+](https://img.shields.io/badge/Android-6.0%2B-ff00cc?style=flat-square)
![Java](https://img.shields.io/badge/Java-pur%20framework-ffd700?style=flat-square)

[Discord](https://discord.republiquehagridienne.com) · [Code source](https://github.com/SovietHagrid/Colibri-Neon-Android-Theme)

</div>

---

Colibri Neon est un launcher Android inspiré du thème KDE Plasma « RSH thème néon » (République Hagridienne) :
traits de 2 px, ombres dures roses, polices VT323 / Orbitron / Press Start 2P et pack d'icônes « Hagridienne Néon »
(285 icônes, environ 5 180 alias). Son comportement s'inspire de One UI.

> **État du projet** : le launcher n'a pas été testé sur tous les appareils. Les rapports de bogues et les
> contributions sont les bienvenus.

## Fonctionnalités

**Accueil**
- Pages horizontales (points de page), icônes d'apps et widgets, dock de 4 apps et bouton ⭐ pour le tiroir.
- Appui long sur une icône ou un widget pour le déplacer (entre les pages en poussant sur un bord). Zones
  RETIRER / DÉSINSTALLER en haut ; relâcher sans bouger ouvre le menu de l'élément.
- Appui long sur le vide : ajouter un widget, ajouter ou supprimer une page, verrouiller l'accueil, réglages.
- Dossiers, partagés entre l'accueil et la bibliothèque, avec réorganisation des apps par glisser-déposer.
- **Raccourcis** : liens web (« Raccourci web… »), raccourcis d'applications proposés par les apps (appui long sur une
  icône du tiroir, ou « Raccourci d'application… »), et demandes « Ajouter à l'écran d'accueil » envoyées par d'autres
  apps (par exemple un dossier d'un explorateur de fichiers). Ils s'affichent dans des tuiles néon.

**Bibliothèque d'applications**
- Tiroir paginé, recherche instantanée, 3 à 6 colonnes, applications masquables.
- Se met à jour dès qu'une app est installée, mise à jour ou désinstallée.

**Widgets**
- Widgets Android (AppWidgetHost, configuration, redimensionnement).
- Quatre widgets internes, redimensionnables (appui long, puis « Redimensionner… ») : **horloge** (avec le message du « troubadour », téléchargé en UTF-8 et gardé en cache
  hors ligne), **panneau d'état**, **recherche**.
- **Météo** (Open-Meteo) : ville au choix ou position en temps réel, unités métriques ou impériales, mode avancé
  (vent, rafales, pression), prévisions heure par heure.

**Apparence**
- Fond d'écran **ANIMÉ** (par défaut : étoiles qui scintillent, étoiles filantes), **FIXE** (économise les
  ressources) ou **PERSO** (image de la galerie). L'animation s'arrête en mode économie d'énergie.
- Style d'icônes « Néon » (pack du thème) ou « Original », avec changement d'icône app par app.

**Mises à jour**
- Quand le launcher est ouvert, il vérifie au plus une fois par jour s'il existe une nouvelle *release* sur
  [GitHub](https://github.com/SovietHagrid/Colibri-Neon-Android-Theme/releases) et envoie une notification. Un appui sur la
  notification ouvre la page de la publication. Aucune donnée personnelle n'est envoyée (simple requête publique à l'API
  GitHub). Réglages → « Alerte nouvelle version » (OUI / NON) et « Vérifier les mises à jour ».
- Pas de service en arrière-plan : la vérification a lieu à l'ouverture du launcher.

**Tablettes**
- Mode bureau (Réglages → « Mode bureau » : NON / OUI / AUTO) : paysage, grille large, bureaux virtuels, barre des
  tâches avec menu démarrer, apps épinglées, batterie, heure et date.

## Installation

1. Télécharge l'APK depuis les *Releases* du dépôt, ou compile-le (voir plus bas).
2. Autorise l'installation depuis ta source (navigateur, gestionnaire de fichiers).
3. Ouvre l'app, puis choisis Colibri Neon comme application d'accueil (Réglages → « Launcher par défaut… »).

### Permissions

| Permission | Pourquoi |
|---|---|
| `QUERY_ALL_PACKAGES` | lister toutes les apps installées pour la bibliothèque |
| `REQUEST_DELETE_PACKAGES` | la zone « Désinstaller » |
| `BIND_APPWIDGET` | héberger les widgets Android |
| `INTERNET` | météo (Open-Meteo) et message du troubadour |
| `ACCESS_COARSE_LOCATION` | météo à la position approximative (optionnelle, mode AUTO) |
| `POST_NOTIFICATIONS` | notification « nouvelle version disponible » (Android 13+, demandée seulement à ce moment-là) |

Aucune donnée n'est collectée ni envoyée à un serveur du projet. La position n'est utilisée que pour demander la
météo, avec des coordonnées arrondies.

### Play Protect

L'APK distribué ici est signé avec une clé de débogage. Selon l'appareil, Google Play Protect peut afficher un
avertissement à l'installation (combinaison de permissions larges et d'une app installée hors du Play Store).
Il suffit alors de choisir « Installer quand même ». Tu peux aussi compiler l'APK toi-même avec ta propre clé.

## F-Droid

Le projet est conçu pour être publiable sur F-Droid :

- 100 % logiciel libre : code, icônes et fonds d'écran sous MIT, polices sous SIL OFL 1.1 ; aucune bibliothèque
  tierce, aucun service de Google, aucun pistage, aucune publicité.
- Compilation **Gradle** standard (`./gradlew assembleRelease`, ou `gradle assembleRelease`) en plus du script
  `tools/build_apk.sh`. Le dossier `app/` suit la structure Gradle ; l'application n'a aucune dépendance.
- Métadonnées de la fiche dans [`fastlane/metadata/android/`](fastlane/metadata/android) (fr-CA et en-US : titre,
  descriptions, notes de version, icône).
- Brouillon des métadonnées F-Droid dans [`docs/`](docs/fdroiddata-com.republiquehagridienne.colibri.yml).
- Services réseau utilisés : [Open-Meteo](https://open-meteo.com) (météo, sans clé d'API), un fichier texte
  hébergé sur republiquehagridienne.com (message du troubadour) et l'API publique de GitHub (alerte de nouvelle
  version, désactivable dans les réglages). Si F-Droid préfère qu'une app qu'il distribue ne vérifie pas ses mises à jour
  elle-même, mets `upd_check` à `false` par défaut dans `Prefs.java`.

Pour publier une version : mets à jour `versionCode` et `versionName` dans `app/build.gradle`,
`app/src/main/AndroidManifest.xml` et `tools/build_apk.sh`, ajoute `fastlane/metadata/android/*/changelogs/<versionCode>.txt`,
puis crée une étiquette Git `vX.Y.Z`. F-Droid signe l'APK avec sa propre clé : la clé de débogage du dépôt ne sert
qu'aux builds locaux.

## Comment les icônes sont associées aux apps

1. `package_map.txt` : environ 620 noms de paquets Android courants → icône du pack.
2. Nom de paquet et libellé comparés aux alias du pack.
3. Mots-clés (caméra, calculatrice, messages, banque, jeux…) → icône générique du pack.
4. Sinon : tuile néon générée autour de l'icône d'origine de l'app.

Pour ajouter une app : éditer `tools/maps_src.txt`, puis `python3 tools/build_maps.py app/src/main/assets`.

## Compiler

Avec Gradle (JDK 17 et SDK Android 34) :

```sh
gradle wrapper --gradle-version 8.7   # une seule fois, puis commit du dossier gradle/ et de gradlew
./gradlew assembleRelease
```

Sans Gradle (Debian / Ubuntu) :

```sh
sudo apt install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 librsvg2-bin imagemagick
ICON_SVG=chemin/vers/start-here.svg tools/build_apk.sh
```

L'APK `Colibri-Neon-Launcher.apk` est écrit dans `build/`. Au premier build, une clé `rh-debug.keystore` (mot de
passe `android`) est créée si elle n'existe pas. Garde-la pour pouvoir mettre à jour l'app par-dessus une
installation existante, et **ne la publie jamais** (elle est dans `.gitignore`).

Régénérer les icônes depuis le pack :

```sh
python3 tools/build_icons.py chemin/hagridienne-neon/scalable/apps app/src/main/assets
python3 tools/build_maps.py app/src/main/assets
```

Test de la logique d'association des icônes (JVM) : voir `tools/test/`.

## Structure

```
app/src/main/java/com/republiquehagridienne/colibri/   code (HomeActivity, NeonBackground, Builtins, IconIndex…)
app/src/main/assets/                                    icônes, index, polices, licences
app/src/main/res/                                       ressources Android
tools/                                                  scripts de build et de génération d'icônes
```

Contraintes de code : framework Android pur (minSdk 23, targetSdk 34), pas d'AndroidX, pas de lambdas
(`--release 8`).

## Contribuer

Les issues et les pull requests sont bienvenues : bogue sur un appareil précis, icône manquante pour une app
courante (ajoute-la dans `tools/maps_src.txt`), traduction, idée de fonctionnalité. Pour une grosse modification,
ouvre d'abord une issue pour en discuter.

## Licences

- **Tout le projet** (code Java, scripts `tools/`, manifeste, ressources, pack d'icônes « Hagridienne Néon » et
  icônes `rh-*`, fonds d'écran générés) : licence **MIT**, voir [`LICENSE`](LICENSE). © 2026 Soviet_Hagrid.
- **Polices** VT323, Orbitron et Press Start 2P : SIL OFL 1.1 (`app/src/main/assets/licenses/OFL-*.txt`), qui
  restent sous leur propre licence.
- Le thème global KDE Plasma « République Hagridienne » est un projet distinct, avec sa propre licence. La licence
  MIT de ce dépôt ne le concerne pas.
- Les marques et logos de tiers restent la propriété de leurs titulaires.

---

## English summary

**Colibri Neon** is a neon, retro-futuristic Android launcher written in plain Java against the Android framework
(no AndroidX, no Gradle). It has paged home screens, widgets, folders, a paged app drawer, a weather widget
(Open-Meteo, optional location), an animated starry wallpaper (or a custom image), and a desktop mode for tablets.
Build it with `tools/build_apk.sh` (see "Compiler" above). Released under the MIT licence; fonts are under SIL OFL 1.1.
The launcher has not been tested on every device: bug reports and contributions are welcome.
