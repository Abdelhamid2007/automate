# Déclic ⚡ — automatisation pour Android

Déclic est une application Android d'automatisation : vous créez des **profils** (« quand… ») reliés à des **tâches** (« alors… »), avec des **variables**. Conçue pour le Samsung Galaxy S24 Ultra (Android 14/15, One UI), elle fonctionne sur Android 10 et plus.

## Installer l'application sur votre téléphone

1. Sur le téléphone, ouvrez la page **[Releases](../../releases/latest)** de ce dépôt et touchez le fichier **`Declic-v0.1.X.apk`** (édition Standard) pour le télécharger.
2. Ouvrez le fichier téléchargé (notification de Chrome ou appli **Mes fichiers › Téléchargements**).
3. Si Android demande l'autorisation : touchez **Paramètres**, activez **Autoriser à partir de cette source**, puis revenez.
4. Touchez **Installer**. Si **Play Protect** affiche un avertissement (appli inconnue), touchez **Plus de détails › Installer quand même**.
5. Ouvrez **Déclic**, puis touchez l'icône ⚠ en haut à droite et accordez les autorisations dont vous avez besoin.

### Deux éditions

- **Standard** (`Declic-v0.1.X.apk`) : tout sauf le déclencheur « Notification reçue ». À installer en priorité.
- **Complète** (`Declic-complet-v0.1.X.apk`) : ajoute « Notification reçue ». Comme elle lit les notifications, la protection anti-fraude de Google Play Protect bloque son installation depuis le navigateur (« App blocked to protect your device »). Pour l'installer quand même : Play Store › photo de profil › **Play Protect** › ⚙ › désactivez **Analyser les applis avec Play Protect**, installez l'APK, puis réactivez l'option. Elle s'installe par-dessus la Standard sans perdre vos profils.

### Réglages Samsung importants

- **Batterie** : Paramètres › Batterie › Limites d'utilisation en arrière-plan › **Applications jamais en veille** › ajoutez Déclic. Sans cela, One UI peut arrêter la surveillance.
- **Paramètres restreints** (accès aux notifications grisé) : Paramètres › Applications › Déclic › menu **⋮** en haut à droite › **Autoriser les paramètres restreints**, puis réessayez.
- La notification permanente « Déclic surveille vos profils » est normale : c'est elle qui garde l'automatisation active. Vous pouvez la réduire au minimum dans les réglages de notifications.

### Mettre à jour

Installez simplement le nouvel APK par-dessus l'ancien : vos profils et tâches sont conservés.

## Utilisation

- **Profils** : un profil devient actif quand *tous* ses déclencheurs sont vrais. Il lance alors sa tâche d'entrée, puis sa tâche de sortie quand il redevient inactif. Le point vert indique un profil actif.
- **Tâches** : une suite d'actions exécutées dans l'ordre. Chaque action peut avoir une condition (« exécuter seulement si %BATT est inférieur à 20 »). Le bouton ▶ lance une tâche à la main pour la tester.
- **Variables** : écrivez `%NOM` dans n'importe quel texte. Un nom en **MAJUSCULES** est global et enregistré ; un nom en **minuscules** est local à une exécution. Variables intégrées : `%HEURE`, `%DATE`, `%JOUR`, `%BATT`, `%CHARGE`, `%WIFI`, `%BT`, `%APP`, `%LAT`, `%LON`, `%NTITRE`, `%NTEXTE`, `%NAPP`, `%PROFIL`.
- **Journal** : chaque exécution et chaque erreur (par ex. une autorisation manquante) y apparaît.

Des exemples (désactivés) sont créés au premier lancement : « Batterie faible », « Nuit », et une tâche « Compteur » qui montre les variables.

## Ce que contient cette première version

| Déclencheurs | Actions |
|---|---|
| Heure (plage ou minute précise, jours de la semaine) | Notification, toast, vibration, lecture vocale |
| Application ouverte | Lampe torche |
| Niveau de batterie | Mode sonnerie (silencieux / vibreur / normal), volume |
| En charge / sur batterie | Ne pas déranger |
| Wi-Fi connecté (n'importe lequel ou un réseau précis) | Luminosité (niveau ou automatique) |
| Bluetooth connecté (n'importe quel appareil ou un précis) | Ouvrir une appli, ouvrir un lien |
| Lieu (rayon autour d'un point) | Panneau rapide Wi-Fi / Internet / Bluetooth / Volume / NFC |
| Notification reçue (appli + texte, édition Complète) | Définir / effacer une variable (avec calcul), attendre, lancer une autre tâche, arrêter |

### Pas encore inclus

- Activer/désactiver directement le Wi-Fi, le Bluetooth, les données mobiles ou le mode avion : Android l'interdit aux applis depuis Android 10/13. Déclic ouvre à la place le panneau de réglage rapide.
- Boucles, sauts et blocs Si/Sinon (seules les conditions par action existent).
- Widgets, tuile de réglages rapides, raccourcis d'écran d'accueil, scènes/écrans personnalisés.
- Déclencheurs écran allumé/éteint, appels, SMS, capteurs (secousse, orientation), NFC.
- Import/export de la configuration depuis l'interface.

## Compilation

Chaque push sur `main` compile l'APK avec GitHub Actions et publie une nouvelle version dans **Releases**. Localement : `./gradlew assembleRelease` (JDK 17 et SDK Android 35).

L'APK est signé avec `app/declic.keystore`, une clé de test volontairement incluse dans le dépôt pour que chaque version puisse s'installer par-dessus la précédente. Ne l'utilisez pas pour une publication sur le Play Store.

Kotlin, Jetpack Compose, Material 3, kotlinx.serialization.
