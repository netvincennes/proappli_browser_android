# ProAppli Private Browser — Android (com.proappli.browser)

Version Android **0.16.1** du navigateur libre et local-first de ProAppli.
Application Kotlin/Compose avec **Android System WebView** (Chromium), **Nostr (NIP-07, relais, fil, messages privés, contacts)** et **zaps Lightning**.

- Paquet : `com.proappli.browser` — libellé : « Private Browser »
- Licence : GPL-3.0-or-later (voir LICENSE ; la partie serveur `proappli.com` est AGPL-3.0-or-later)
- Signature release : clé officielle Proappli (`~/.android/proappli-release.keystore`), même certificat que Talk.

## Nouveautés 0.16.1

- Avatars Nostr : un vrai visage pour chaque npub, le même que sur ordinateur et dans les jeux (profil, messages, fil, forums, annonces, contacts).
- Menu plus court : chaque commande à un seul endroit, trois sections à déplier. Un nouvel onglet s'ouvre depuis la liste des onglets.

## Nouveautés 0.16.0

- **Menu complet** : toutes les pages et actions sont de nouveau visibles, sans sous-menu, dans un volet en bas de l'écran. « Plein écran » marche partout, « Identité Nostr » est de retour.
- **Appui long** sur une image, une vidéo ou un lien d'un site (Facebook, Instagram, TikTok, X…) : enregistrer la vidéo, le son seul, l'image, toutes les images ou le texte. Chaque fichier va dans le bon dossier de « Mes fichiers » (images, videos, music…) ; sans dossier choisi, ou en navigation privée, dans Téléchargements.
- **Enregistrer…** (menu ⋮) : vidéo, son, images, texte, page entière `.mhtml`, PDF, et fichiers récents. Vidéos avec yt-dlp, sans ffmpeg (son en `.m4a`) ; l’application passe de 23 à 43 Mo.
- **Mes vidéos** `pb://videos`, **Ma musique**, **Mes images** `pb://images` : lecture, albums, étiquettes, recherche d'images libres (Openverse). Mêmes fichiers que sur ordinateur.
- **Petites annonces** `pb://ads` (NIP-99) et **forums** `pb://forums` Nostr.
- **Envoyer un fichier** `pb://links` : gros fichiers avec PairDrop, petits fichiers (20 Mo au plus) par un lien public Blossom (`profiles/default/blossom.json`).
- Les sites peuvent demander un fichier à envoyer, et les fichiers fabriqués par une page (`blob:`) sont enregistrés.
- **Langues** : français et anglais, selon le téléphone ou au choix dans Paramètres. Voir « Ajouter une langue ».
- **Affichage** (nouveau) : taille du texte des sites et thème.

## Nouveautés 0.15.0

- **Son ou vidéo en texte** (Mes fichiers, bouton 📝) : tout se fait sur le téléphone, écran éteint si l'on veut. Modèle français, anglais, allemand, espagnol de 104 Mo, téléchargé une seule fois après accord et effaçable. Téléphones 64 bits ; l'application passe de 13 à 23 Mo.

## Nouveautés 0.14.1

- Nouveau jeu Taxi Gaga dans `pb://play` : un taxi dans les vraies rues de Paris et de Vincennes, en 3D, au doigt ou à la manette.

## Nouveautés 0.14.0

- **Barre du bas, à portée du pouce :** Retour, Accueil, Onglets (avec leur nombre) et Menu. Un nouvel onglet, normal ou privé, s'ouvre depuis la liste des onglets.
- **Liste des onglets** en bas de l'écran, avec de grandes lignes et un bouton pour l'onglet privé.
- Paramètres › « Barre en bas de l'écran » pour revenir à l'affichage d'avant.

## Nouveautés 0.13.1

- **Livres EPUB** : un fichier `.epub` touché dans une autre application peut s'ouvrir dans Private Browser (Android demande laquelle utiliser).

## Nouveautés 0.13.0

- **Podcasts** dans `pb://music` : même liste prête que l'ordinateur (`assets/podcasts_presets.json`), recherche dans l'annuaire Apple Podcasts, ajout d'une adresse, épisodes avec pause, −15 s, +30 s et position. Abonnements dans `profiles/default/podcasts.json`.
- **Radios** : Radio Courtoisie (direct).

## Nouveautés 0.12.1

- Le jeu bébé (dès 2 ans) de `pb://play` s'ouvre maintenant depuis proappli.com.

## Nouveautés 0.12.0

- **Rechercher dans mes actualités :** cherchez par mots dans vos abonnements et dans les sources du catalogue de votre choix, sans vous y abonner. La recherche se fait sur l'appareil ; « Chercher dans toute la presse » n'envoie vos mots à proappli.com que si vous touchez ce lien.
- Adresses de L'Humanité, Clubic et Capital corrigées dans le catalogue.

## Nouveautés 0.11.1

- **Jeux `pb://play`** : ajout de JetDave (plateforme et jet pack, 32 niveaux, 8 boss). Avec un profil Nostr, le score signé est publié au classement.

## Nouveautés 0.11.0

- **Échanger son adresse Nostr** (Contacts, Messages privés) : QR code, partage Android, SMS, e-mail, copie. « Coller » retrouve l'adresse dans un message entier, « Scanner » lit le QR code. Une adresse partagée depuis une autre application, ou un lien `nostr:`, ouvre l'ajout de contact.
- **Mes adresses** : les comptes de l'utilisateur dans Contacts, avec nom ou pseudo facultatif.
- **IA pour les livres** : bouton « Analyser avec l'IA » dans « Mes livres » et pendant la lecture. Questions sur le livre entier, avec les passages cités, et résumé. Refusé depuis un onglet privé.
- **Choix de l'IA `pb://ai`** (Paramètres) : compte OpenRouter, ou serveur de l'utilisateur (Ollama ou compatible). Clés chiffrées par Android Keystore dans `profiles/default/ia.json`.
- `data/Ai.kt` : `http://` accepté seulement vers le réseau local, aucune redirection suivie, `data_collection: deny` sur OpenRouter (sauf modèles gratuits, avec avertissement). Serveur sans carte graphique : textes plus courts. Modèle « cloud » d'Ollama : signalé.
- `BookIndex` : recherche par mots dans tout le livre, aidée par des mots proposés par l'IA. Discussions gardées dans `profiles/default/livres-ia.json`, effacées avec le livre.
- Essai réel facultatif : `AiTest.essai_reel` (variables `IA_LIVRE`, `IA_QUESTIONS`, puis `IA_CLE`, ou `IA_SERVEUR` et `IA_MODELE`).
- Pas encore sur Android : Atelier, projets, recherche par le sens, IA dans le téléphone.

## Nouveautés 0.10.6

- Accueil plus simple : douze icônes (les mêmes que sur ordinateur) et vos favoris.
- Barre : bouton Accueil sur toutes les pages ; « Précédent » y ramène au site que l'on lisait.
- Menu ⋮ raccourci : seulement le navigateur et la page ; suivant, favori, partager et recharger en icônes.

## Nouveautés 0.10.5

- `pb://donate` : soutenir le projet par carte (Stripe), chaque mois ou en bitcoin. Demande discrète sur l'accueil, après 3 jours, jamais en navigation privée.
- « À propos » : les services de l'Espace Informatique de Vincennes, qui crée le navigateur.

## Nouveautés 0.10.4

- Météo : vos villes en haut pour en changer d'un geste, ajout d'une ville en bas, plus de villes prédéfinies.
- À propos : crédits (sources et logiciels utilisés).

## Nouveautés 0.10.3

- Contacts : la fiche de l'auteur est ajoutée une seule fois dans chaque profil ; elle peut être supprimée.

## Nouveautés 0.10.2

- TV en direct : les thèmes ne montrent plus que les pays proposés et les langues principales.

## Nouveautés 0.10.1

- TV en direct : thèmes Films, Séries et Enfants ; les chaînes qui ne répondent pas restent cachées.

## Nouveautés 0.10.0

- **TV en direct `pb://tv`** (accueil, menu ⋮) : chaînes gratuites d'Europe, des États-Unis, d'Israël et des Philippines, listes par langue et par thème, programme TV (France), favoris, ajout d'un flux ou d'une liste IPTV, plein écran. Les chaînes qui ne répondent pas sont cachées.
- **Mes fichiers `pb://files`** : dossier choisi par l'utilisateur (`proappli/monapp`), le même que Proappli Talk. Projets, livres et marque-pages (un fichier `.url` par lien, même format que sur ordinateur), recherche, ouverture avec une autre application. Un lien ou un fichier modifié ailleurs n'est jamais écrasé ; si le dossier est absent, rien n'est perdu. Ni clé ni mot de passe n'y est écrit.
- Un onglet privé n'enregistre plus aucun favori.

## Nouveautés 0.9.1

- **Jeux `pb://play`** : ajout de Glouton (labyrinthe, joystick tactile), Heal Battle (cartes) et Pingouins (puzzle).

## Nouveautés 0.9.0

- **Livres `pb://books`** (accueil, menu ⋮) : recherche dans les catalogues libres (Projet Gutenberg, Wikisource, Internet Archive), téléchargement et lecture ; liens vers Amazon, Fnac, Kobo, Les Libraires, Gallica, Google Livres, WorldCat et ProAppli (rien n'est envoyé avant de toucher un bouton).
- **Bibliothèque** `profiles/default/books/` au même format que le bureau : favoris, reprise de la lecture, ajout d'un fichier EPUB ou TXT de l'appareil. Un EPUB téléchargé sur un site en `https://` y est aussi ajouté (jamais depuis un onglet privé). DRM refusé.
- **Lecture** : sommaire, taille du texte, lecture à voix haute avec la voix installée sur l'appareil ; titres et boutons nommés pour TalkBack.
- Pas encore sur Android : dossiers, images des livres, impression, traduction et IA, page des fichiers texte du bureau.

## Nouveautés 0.8.0

- **Nostr social avancé** : onglets **Découvrir / Suivis** dans `pb://feed` ; liste d'abonnements locale `profiles/default/follows.json` (même format que `core/follows.py`), bouton « ＋ Suivre / ✓ Suivi » sur chaque note ; **réactions NIP-25** (kind 7, compteur et ❤️ par note, publication « + ») ; **republications NIP-18** (kind 6 avec JSON de la note d'origine) ; fil « Suivis » filtré sur les auteurs suivis.

## Nouveautés 0.7.0

- **`pb://weather`** : météo Open-Meteo (sans clé, sans GPS) — recherche de ville (géocodage Open-Meteo), villes prédéfinies, météo actuelle, prévisions 7 jours, prochaines heures, qualité de l'air (EAQI) ; préférences `profiles/default/weather.json` comme le bureau.
- **`pb://music`** : webradios — 116 presets du bureau (`assets/radios_presets.json`), favoris ★, radios personnelles, lecture via ExoPlayer (media3, HLS inclus) en avant-plan, `profiles/default/radios.json`.
- **`pb://news`** : actualités RSS/Atom — catalogue du bureau (`assets/feeds_catalog.json`), abonnements dans `profiles/default/feeds.json` (défauts du bureau), lecture des articles dans un onglet, flux personnalisé.

## Nouveautés 0.6.0

- **Gestionnaire de mots de passe `pb://passwords`** : coffre local `profiles/default/passwords.enc` (AES-256-GCM, même format que le bureau) dont la clé 32 octets est chiffrée par Android Keystore (`passwords.key`, préfixe `pbsec1:`) ; page de gestion (recherche, afficher/masquer, copier identifiant/mot de passe, QR, ajouter, supprimer, tout supprimer).
- **Remplissage automatique et proposition d'enregistrement** dans WebView via un script injecté au démarrage (même logique que le bureau), uniquement sur `https://` (et `localhost`/`127.0.0.1`), désactivable (`passwords_enabled`), sites « jamais enregistrés ».
- **Import/export CSV** compatibles Firefox, Chrome/Edge/Brave, Bitwarden, KeePassXC (via le sélecteur de fichiers Android).
- `passwords.key` d'un profil bureau venu en clair est rechiffré par Keystore à la première ouverture.

## Nouveautés 0.5.0

- **Partager une page** : menu ⋮ › Partager… (feuille de partage Android), Copier le lien, Partager sur Nostr (brouillon de note prérempli dans `pb://feed`). L'application reçoit aussi les liens/texte partagés depuis d'autres applications (filtre `ACTION_SEND`).
- **Imprimer / PDF** : menu ⋮ › Imprimer / Enregistrer en PDF… (boîte d'impression Android avec « Enregistrer au format PDF »).
- **Enregistrer la page en MHTML** : `WebView.saveWebArchive` puis choix du fichier via le sélecteur Android (`.mhtml`).
- **Image dans un message privé via Blossom** : bouton 📷 Image dans `pb://dm` ; l'image est réduite à 300 px max (PNG), envoyée sur le serveur Blossom (`blossom_server_url`, défaut https://blossom.primal.net) avec l'authentification NIP-24242 signée par le profil actif, puis le lien public est ajouté au message (NIP-17/NIP-04).
- `settings.json` : clé `blossom_server_url` (comme le bureau).

## Nouveautés 0.4.0

- **Profil public Nostr (kind 0)** : depuis `pb://nostr`, publier nom, présentation et adresse Lightning `lud16` sur les relais de profils (nom et `lud16` mis en cache localement et dans `identities.json`).
- **Zaps NIP-57 sur les notes du fil** : bouton « ⚡ Zapper » sur chaque note de `pb://feed` (montant, message) ; l'adresse `lud16` est lue dans le profil kind 0 de l'auteur, la demande de zap inclut l'id de la note (`e` tag), puis facture QR / portefeuille sur `pb://zaps`.
- **Gestion des relais Nostr** : liste des relais dans Paramètres (ajouter `wss://…`, retirer), stockée dans `nostr.db` (`_nostr_relays`, comme le bureau).
- **Ajout rapide aux contacts** depuis une note du fil (« ＋ Contact »).

## Nouveautés 0.3.0

- **Couche relais Nostr** (`NostrRelayClient`, OkHttp WebSocket) : requêtes `REQ` jusqu'à `EOSE` avec délai maximal et publication `EVENT` jusqu'à `OK`, sur les relais par défaut (relay.damus.io, nos.lol, relay.nostr.band) stockés dans `profiles/default/nostr.db` (`_nostr_relays`), comme sur le bureau. Connexions uniquement sur action explicite.
- **`pb://feed`** : fil public (notes kind 1) lu sur les relais, cache local `_nostr_events`, profils kind 0 (`_nostr_profiles`) pour les noms, publication d'une note avec le profil actif (mode anonyme = lecture seule).
- **`pb://dm`** : messages privés **NIP-17** (NIP-44 + NIP-59 gift wraps kind 1059, sceau kind 13, rumor kind 14) par défaut, repli **NIP-04** avec les anciens clients ; synchronisation à la demande, cache `_nostr_dms` (même schéma que le bureau), conversations et envoi.
- **`pb://contacts`** : carnet local dans `browser.db` (`_contacts`, même schéma que le bureau) ; ajout manuel (npub/nprofile/hex), suppression, bouton « Écrire » vers `pb://dm`, association automatique des profils et correspondants aux contacts.
- Nouvelle dépendance : OkHttp 4.12.0 (WebSocket) ; crypto NIP-44/NIP-17 en Kotlin pur (ChaCha20, HKDF, HMAC-SHA256), testée avec les vecteurs du bureau.
- Pages bilingues mises à jour, raccourcis sur l'accueil (Fil public, Messages privés, Contacts, Zaps) et menu ⋮.

## Nouveautés 0.2.0

- **Plein écran** : plein écran HTML5 (`onShowCustomView` : jeux, vidéos, `requestFullscreen()`) et mode immersif manuel (menu ⋮ › Plein écran) ; sortie par le bouton « ✕ Quitter le plein écran », le bouton Retour ou Échap.
- **Mises à jour automatiques** : manifeste signé Ed25519 `pb-update-android.json` (produit `private-browser-android`, clé publique du bureau), vérification au plus une fois par jour (`update_check = ask|on|off` dans `settings.json`), téléchargement de l'APK avec vérification SHA-256 puis installation via le fournisseur de fichiers et l'installateur Android (confirmation système, même clé Proappli → mise à jour sur place). Page `pb://update`.
- **Thèmes du bureau** : les 8 fichiers `.theme.json` de `data/themes` sont embarqués dans `assets/themes` et appliqués à Material 3 via `theme_id` (ou « Système » avec `theme_id = "auto"`).
- **Favoris complets** : modification (URL, titre, dossier), dossiers, ordre (monter/descendre), export/import JSON compatibles `bookmarks.json`.
- **`pb://about?lang=fr|en`** bilingue avec sélecteur de langue.
- **`pb://dns`** : explication du DNS privé Android (WebView utilise le DNS système), détection du DNS privé actif et liste de fournisseurs à copier (AdGuard, famille, Cloudflare, Quad9, Mullvad, UncensoredDNS).
- **Listes de blocage** : catalogue activable/désactivable (ads-trackers, phishing-local, StevenBlack, AdAway, Phishing Army) et bouton de mise à jour des listes hosts téléchargeables dans `data/lists/`.
- **`pb://zaps`** : adresse Lightning `lud16` du profil, préparation d'un zap NIP-57 (demande signée + facture Lightning via LNURL-pay), QR et ouverture du portefeuille via `lightning:` ; don à ProAppli (`proappli@blink.sv`).
- **Écrire à ProAppli** : menu ⋮ › « Signaler un bug / une idée » (e-mail prérempli vers `contact@proappli.com`, informations techniques optionnelles, lien GitHub issues).

## Ce que fait la V1

- **Premier lancement (obligatoire)** : créer un compte Nostr ou importer un compte existant (nsec/npub/nprofile/clé hex collés, ou **QR code** scanné par la caméra via ZXing, sans Google Play Services). La clé privée est chiffrée par Android Keystore.
- **QR code** : génération du QR npub et du QR nsec (sauvegarde / import sur un autre appareil) dans ⋮ › Identité Nostr.
- **Avatars** : portraits « Office Portraits » (David J. Chemla, CC0) calculés depuis le npub par `data/Avatars.kt`, sans réseau ; mêmes visages que sur ordinateur et dans les jeux. Affichés dans le profil, les messages, le fil, les forums, les annonces et les contacts.
- **Sélecteur de profil Nostr (0.1.1)** : avatar fixe à droite de la barre d'onglets ; un tap ouvre une feuille du bas pour choisir un profil ou passer en **🕶 Anonyme** (`active_id = "anon"` dans `identities.json`, comme le bureau). En anonyme, aucune clé n'est exposée : NIP-07 refuse immédiatement (« Mode anonyme : aucun profil Nostr partagé ») sans dialogue, les jeux ProAppli ne reçoivent aucune clé. Choix retenu au redémarrage ; les pages de jeux `proappli.com/_play/*` sont rechargées au changement.
- Onglets normaux et privés, barre d'adresse et de recherche (moteurs ProAppli Search, DuckDuckGo, Startpage, Brave, Qwant).
- Accueil local `pb://home`, `pb://play` (catalogue des jeux web ProAppli, mêmes liens que le bureau ; `pb://play/chess` ouvre les échecs), pages internes : `pb://about`, `pb://bookmarks`, `pb://history`, `pb://settings`, `pb://nostr` (alias `pb://identity`, `pb://backup`). Les autres `pb://` affichent « page non disponible sur Android ».
- Blocage des publicités/pisteurs par interception des requêtes (liste intégrée + listes blanche/noire des réglages), bouclier 🛡 par site, comptage dans `_blocked_events`.
- Niveaux de protection : Standard, Strict (passage forcé en HTTPS), Désactivé. Nettoyage des paramètres de suivi (`utm_*`, `fbclid`, `gclid`, `si`…).
- Favoris, historique, réglages avec les **mêmes fichiers et formats** que la version Linux/Windows.
- Téléchargements via Android DownloadManager, ouverture externe des liens `mailto:`/`tel:`.
- Rôle de navigateur par défaut (Android 10+ : `RoleManager.ROLE_BROWSER`) et réception des liens http/https.
- **Nostr V1** : création/import d'identité secp256k1, npub/nsec (NIP-19), NIP-04, signature BIP-340 (NIP-01) et fournisseur **NIP-07** (`window.nostr` : `getPublicKey`, `signEvent`, `getRelays`, `nip04.encrypt/decrypt`) avec demande d'accord par site et liste « Toujours » (`nip07_sites.json`).
- Variables `__pb_nostr_pubkey_hex`, `__pb_nostr_can_sign`, `__pb_identity_name`, `__pb_profile` exposées uniquement sur `proappli.com/_play/*` (SDK PB Games), comme sur le bureau.

## Compatibilité avec Linux / Windows

| Fichier / URL | Détail |
|---|---|
| `profiles/default/settings.json` | Clés identiques à `core/config.py` (`home_url`, `search_url`, `search_name`, `adblock_enabled`, `https_only`, `protection_level`, `whitelist`, `blacklist`, `clean_on_exit`, `enabled_blocklists`, etc.). Les clés propres au bureau sont conservées. |
| `profiles/default/bookmarks.json` | Tableau `[{title, url, added_at, folder}]` (`core/bookmarks.py`). |
| `profiles/default/browser.db` | SQLite `_history(id, url, title, visited_at)` et `_blocked_events(id, host, url, reason, blocked_at)` (`core/storage.py`). |
| `data/lists` (intégré) | `assets/lists/ads-trackers.txt`, même format hosts/domaines/`||domaine^`. |
| `profiles/default/identities.json` | `{active_id, identities:[{id, name, role, npub, nsec, lud16, i2p_*, avatar_*, created_at, backup_done_at}]}` (`core/nostr.py`). Sur Android, `nsec` est chiffré par Android Keystore avec le préfixe `pbsec1:` (une clé chiffrée sur Android reste chiffrée, non lisible, sur le bureau, et inversement). |
| `profiles/default/nip07_sites.json` | `{"site": "always"}` (`ui_linux/app.py`). |
| `pb://…` et `pb://action/…` | Mêmes adresses ; les pages internes sont rendues en Compose. Un site web ne peut pas naviguer vers `pb://`. |

Sur Android, `<base>` est `filesDir` (dossier privé de l'application, sauvegarde cloud désactivée).
Le DNS est celui du système : pour un DNS chiffré, activer le DNS privé Android (Paramètres › Réseau).

## Limites connues de la V1

- Pas de client mail, messages privés, annonces, forums, radio/météo/vidéos/jeux intégrés, gestionnaire de mots de passe, ni page `pb://feed` (V2).
- Pas de relais Nostr dans l'application (l'identité et NIP-07 fonctionnent sur les sites ; le fil public viendra ensuite).
- Onglets privés : l'historique n'est pas enregistré et cookies/cache sont effacés à la fermeture du dernier onglet privé, mais le WebView partage son stockage de cookies avec les onglets normaux pendant la session (pas de profil WebView isolé).
- `pb://play` : jeux web de proappli.com uniquement ; les jeux intégrés locaux du bureau (Flappy, Pingouins) ne sont pas encore embarqués.
- Pas encore d'upload de fichier, de plein écran vidéo ni de traduction de pages.
- Toolbar sans mode « lecteur » ni regroupement d'onglets.

## Ajouter une langue

1. Copier `app/src/main/assets/lang/en.json` en `<code>.json` (par exemple `es.json`) et mettre le nom de la langue dans `_name`.
2. Traduire les valeurs. La clé est la phrase française ; `{0}`, `{1}` doivent rester. Une phrase absente s'affiche en anglais.

Dans le code : toujours `t("Phrase en français {0}", valeur)`, jamais de texte écrit directement ni de `$` dans la phrase. Les tableaux constants passent par `I18n.text` au moment de l'affichage. `I18nTest` échoue si une phrase manque dans un fichier de langue.

## Compiler

Prérequis : JDK 17, Android SDK (`platforms;android-35`, `build-tools;35.0.0`), Gradle wrapper 8.9.

```bash
echo "sdk.dir=/home/<utilisateur>/mydev/android-sdk" > local.properties   # ou ~/Android/Sdk
./gradlew testDebugUnitTest        # tests unitaires (crypto, formats, blocage)
./gradlew assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease          # signé avec ~/.android/proappli-release.keystore si présent
```

## Publier

L'APK, ses sommes `SHA256SUMS-android-<version>.txt` et l'annonce signée `pb-update-android.json` vont dans
`_resources/downloads/` de proappli.com, l'annonce en dernier. Ne pas déplacer ce dossier : les applications installées
y cherchent leurs mises à jour. Le dossier `_apt/` est réservé aux paquets Linux `.deb`.
Référence : `README.md` du projet `proappli_apt`.

## Intégration continue (GitHub Actions)

Workflow `.github/workflows/android.yml` : tests unitaires, APK release signé avec la clé Proappli, somme SHA-256, manifeste de mise à jour signé Ed25519, artefacts, puis en option release GitHub et publication sur proappli.com (APK, manifeste, `desktop.php` via `tools/update_desktop_php.py`). Déclenchement par tag `v*-android` (publication complète) ou manuel (`workflow_dispatch`).

Secrets du dépôt à renseigner : `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`, `UPDATE_SIGNING_KEY_PEM`, `INFOMANIAK_SSH_KEY`.

## Structure

- `app/src/main/java/com/proappli/browser/data/` : réglages, favoris, historique SQLite, blocage, nettoyage d'URL (miroir de `core/`).
- `app/src/main/java/com/proappli/browser/nostr/` : Bech32/NIP-19, secp256k1/BIP-340/NIP-04/NIP-01, Keystore, identités, script NIP-07.
- `app/src/main/java/com/proappli/browser/browser/` : `BrowserController` (onglets, WebView, ponts JS, navigation).
- `app/src/main/java/com/proappli/browser/ui/` : Compose (barre d'onglets/adresse, accueil, pages internes, dialogues).
- `app/src/test/java/com/proappli/browser/` : tests unitaires (vecteurs calculés avec `private-browser/core`).
