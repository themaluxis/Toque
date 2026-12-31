# Toque personnel pour Monsieur Cuisine Connect

Cette branche cible le Connect sous Android 6. Le paquet de développement conserve `app.toque`, le code 26, la version 0.17.0 et la clé publique du projet. Il peut remplacer une installation existante. Faire une sauvegarde et décider de la stratégie de signature avant tout essai sur le robot.

## Essayer un import Cookomix

Dans **Réglages → Recettes → Mes recettes**, choisir **Importer un lien Cookomix ou coller du texte**. Le même bouton figure dans une nouvelle recette vide. Coller l'adresse HTTPS finale d'une recette publique, de la forme `https://www.cookomix.com/recettes/nom-de-la-recette/`. Appuyer sur **Aperçu**. Le robot télécharge lui-même la page, sans compte Toque, sans jeton IA et sans en-tête d'identification Toque ajouté par l'importateur.

Si BAE fonctionne sur le même Connect, essayer exactement la même URL, au même moment et sur le même Wi-Fi. Relever le message affiché dans Toque.

- Un code HTTP 3xx indique une redirection. Copier l'adresse finale après ouverture dans le navigateur. Les redirections ne sont pas suivies.
- Un code 403 indique un refus du serveur ou d'un intermédiaire. Un 429 invite à attendre avant de réessayer.
- En cas d'erreur TLS, vérifier la date du robot et la chaîne de certificats. En cas d'erreur réseau, vérifier le Wi-Fi et la résolution du nom.
- Une page reçue sans recette lisible peut être dépourvue de données JSON-LD Recipe ou afficher une page intermédiaire. Les pages sont limitées à 3 Mio. Les photos sont facultatives et limitées au répertoire des médias de Cookomix.

On peut coller directement le texte d'une recette Cookomix ou Yummix que l'on est autorisé à lire. Un exemple de contrôle hors ligne figure ci-dessous.

```text
Velouté de démonstration
Pour 2 personnes
Ingrédients
200 g de carottes
Étapes
Ajouter 200 g de carottes
Mixer 10 s/vit. 3
Cuire 5 min/Varoma/vitesse 1
Servir
```

Comparer chaque proposition avec l'original. Dans cet exemple, la première ligne propose une pesée, la deuxième un réglage à vérifier, et les deux dernières restent manuelles. Les expressions composées, vitesses fractionnaires, modes ambigus ou réglages incompatibles restent en texte. Aucune conversion automatique de Varoma, turbo ou cuillère. Vérifier aussi les portions, les quantités, le remplissage et l'accessoire. Les sections d'étapes sont aplaties et le texte collé peut nécessiter une correction des ingrédients.

**Modifier** ouvre l'éditeur de Toque. Seul **Enregistrer** écrit la recette. Le lien figure dans les notes. Si le lien est déjà connu, choisir de conserver, de créer une copie ou de remplacer la recette. Pour du texte collé, la détection utilise le titre et les étapes. La photo cochée est récupérée après la sauvegarde. Tester une annulation, un doublon et une réouverture hors ligne. Un lien Yummix direct ou une page privée ne sont pas pris en charge.

## Utiliser le Raspberry

1. Dans les réglages de l'assistant IA, activer **Traitement cloud**, qui autorise les requêtes réseau. Ouvrir **CLIProxyAPI · API personnelle**. Le Raspberry doit déjà proposer une API compatible Chat Completions.
2. Saisir l'adresse de base avec son port et son éventuel chemin. Le suffixe `/v1` est normalisé. Ne pas ajouter `/chat/completions`. Préférer HTTPS avec un certificat reconnu par Android 6. L'option HTTP local se limite aux IPv4 privées et aux noms en `.local`. Le jeton y circule en clair. Vérifier que le robot résout effectivement le nom.
3. Saisir le jeton seul, puis **Enregistrer et tester les modèles**. Choisir un alias retourné par `GET /v1/models` et enregistrer. Si la liste est indisponible, saisir l'alias manuellement. Le test enregistre la destination et sélectionne ce fournisseur pour le texte. Un alias ne garantit aucune mémoire de conversation.
4. Essayer une recherche, une recette et un rangement des courses. Vérifier la réception des demandes sur le Raspberry sans journaliser les clés. Tester un alias inconnu, une clé refusée et une coupure réseau. Les demandes de texte ne basculent pas vers un autre fournisseur.

Le jeton est chiffré avec le Keystore, lié à l'adresse et supprimé lors d'un changement d'adresse. Les redirections sont désactivées. Pour le retirer, utiliser **Supprimer la clé**. Pour revenir au fonctionnement antérieur, changer le fournisseur de texte. La voix et les images gardent leurs propres fournisseurs. Les laisser désactivées si aucun appel externe n'est souhaité. Vérifier également la destination choisie par CLIProxyAPI sur le Raspberry.

## Suivi sur iPhone et Android

Sur le même Wi-Fi privé, ouvrir **Appairer un téléphone** sur le robot, puis **Android ⇄ Web**. Scanner le grand QR avec l'appareil photo et ouvrir le lien dans Safari ou Chrome. Chaque appareil utilise un nouveau QR valable deux minutes et à usage unique. L'application Toque Compagnon conserve son propre appairage Android.

La page locale en français présente le poids, la température, la recette, l'étape, le temps restant, les minuteurs et les alertes disponibles. Par défaut, la session est en lecture seule. Sur le robot, lever cette restriction pour permettre la pause et l'arrêt lorsque l'état le permet. Le lancement et la reprise restent sur le robot. Aucun éditeur web. Une commande non confirmée nécessite de vérifier le robot. Après une coupure ou une mise en veille, attendre un état actualisé.

Le navigateur conserve la session dans l'onglet pendant au plus 24 h. Révoquer un appareil dans la liste des téléphones. Le serveur du compagnon utilise HTTP en clair. Limiter cet usage à un réseau de confiance et ne jamais ouvrir le port sur Internet.

## Avancer après une pesée

Sur une étape de pesée seule, hors recette IA et avant la dernière étape, activer **Avancer après pesée stable**. L'option vaut pour la séance. Faire la tare et attendre le zéro stable. La cible doit être d'au moins 10 g. Le poids doit rester stable de la cible à 5 % au-dessus, pendant au moins 1,5 seconde. Au-delà, corriger la quantité ou poursuivre manuellement.

Seule la page avance. Toute chauffe ou mise en mouvement après cet ajout demande une action sur le robot. Le passage automatique ne déduit aucun poids d'un volume. Vérifier sous surveillance la tare, deux ingrédients successifs, un retrait, un excès, l'ouverture du couvercle, l'arrêt et le retour arrière. Pour revenir au pas à pas, désactiver l'option.

## Intégrer Toque officiel

Le point de départ commun à `origin/main`, `upstream/main` et `v0.17.0` à la préparation est `0940045a348e869aba0f09d773926c27336bed6a`. Les ajouts se trouvent dans `personal`. Le dépôt local conserve les branches `feature/base`, `feature/proxy`, `feature/import`, `feature/web`, `feature/weigh` et `feature/validation`.

Sur un nouveau clone du dépôt personnel, ajouter le dépôt officiel si nécessaire.

```bash
git remote -v
git remote add upstream https://github.com/Wuki60/MrCuisineVibeConnect.git
```

Depuis la racine du dépôt propre, exécuter au choix les commandes suivantes.

```bash
git switch personal
bash tools/sync-personal.sh stable --check
bash tools/sync-personal.sh
```

La commande de contrôle affiche les commits en attente. Un planificateur local peut l'exécuter chaque semaine. Le script importe les tags dans `refs/toque/stable` et choisit le plus grand numéro `vX.Y.Z`. Pour suivre le développement officiel, remplacer `stable` par `main`. Sans `--check`, si nécessaire, le script crée une branche `sync/…` depuis `personal` et y tente une fusion. Aucun envoi distant.

En cas de conflit, examiner `git status`, résoudre et indexer les fichiers choisis puis exécuter `git merge --continue`. Pour abandonner une fusion en conflit, utiliser `git merge --abort` puis `git switch personal`. Si la branche de synchronisation existe déjà, la reprendre explicitement. Vérifier notamment le workflow, le canal de mise à jour et les contrôles du robot après chaque fusion.

```bash
git diff --stat personal...HEAD
if test -f /workspace/.toque/activate.sh; then source /workspace/.toque/activate.sh; fi
bash gradlew --no-daemon --max-workers=2 :core:test :app:testDebugUnitTest :app:assembleDebug
```

Après revue et validation sur la branche de synchronisation, intégrer uniquement son commit testé.

```bash
tested=$(git rev-parse HEAD)
git switch personal
git merge --ff-only "$tested"
```

Si `personal` a avancé indépendamment, reprendre la fusion et les contrôles. Conserver un tag local pour chaque version réellement validée. Pour annuler un lot, travailler sur une nouvelle branche depuis `personal`, utiliser `git revert` sur les commits concernés en partant du plus récent, tenir compte des correctifs du lot de validation, puis relancer les tests.

## Diffusion et retour arrière

Le workflow de `personal` teste le Connect et dépose un APK de débogage en artefact. La branche principale officielle contient encore un workflow de publication. Vérifier les réglages Actions du fork avant toute mise à jour du miroir. Garder `upstream` comme référence directe.

La vérification officielle est informative. Le canal installable vise la dernière publication de `themaluxis/Toque`. Exemple de convention future pour un tag `v0.17.0.1` avec une unique pièce jointe APK Connect nommée `Toque-personal-Connect-0.17.0.1.apk`. Sans publication correspondante, la vérification peut afficher une erreur. La vérification du paquet, de la signature, de la variante et du code de version ne garantit pas la provenance avec une clé partagée publiquement.

Avant une diffusion décidée séparément, choisir entre remplacement et coexistence, sauvegarder les recettes et les données, tester la restauration, fixer l'identifiant et la clé, augmenter `versionCode` et `versionName`, puis contrôler la construction de publication et sa signature. Prévoir une reconstruction du dernier tag validé avec un code supérieur et la même clé pour le retour arrière. Une désinstallation peut effacer les données privées et les clés.

Relever sur le même Connect avec le même catalogue le temps de démarrage à froid, la latence de recherche, les saccades, la mémoire et le délai d'import. Conserver les conditions Wi-Fi, répéter les mesures et comparer les médianes avant de conclure à un gain.

## Provenance

- Lecture JSON-LD adaptée de [BAE Cuisine](https://github.com/rhaiza93/bae-cuisine/tree/6c9b6c1e6401c2e0b6f551b0bba3ddf7ca95c764), [licence MIT](cook0-LICENSE.txt).
- Découpage du texte adapté de [Camybrith Cooking](https://github.com/Tidusneo/camybrith-cooking/tree/99b4ebcf070a912648e7a08b48f663c6b04b4fd3), [licence MIT](camy-LICENSE.txt).
- [MonsieurCuisineCustom](https://github.com/MennelSari/MonsieurCuisineCustom/tree/2c909bf30d2b18e7f73195cf721eb01ba5530649) étudié pour le parcours d'import. Les limitations et les contrôles du Connect proviennent des profils de Toque.
