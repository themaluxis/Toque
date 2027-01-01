# Toque personnel pour Monsieur Cuisine Connect

Cette branche cible le Monsieur Cuisine Connect sous Android 6. La première version OTA est `0.17.0.2` (code Android 28). Elle conserve le paquet `app.toque` et la clé publique du projet pour être installable par-dessus la version personnelle de test. Sauvegarder ses données avant la première installation.

## Installer et mettre à jour le Connect

- Si **Personal · Connect** apparaît dans **Réglages → Mises à jour**, choisir **Rechercher une mise à jour** puis confirmer **Installer** lorsque le robot est au repos. Toque télécharge l’APK, l’installe et redémarre. Vérifier ensuite la version affichée.
- Si l’appli installée suit encore Toque officiel, [télécharger le premier APK personnel depuis GitHub](https://github.com/themaluxis/Toque/releases/latest) et l’installer une fois sur le Connect selon la procédure habituelle. Le canal personnel sera ensuite accessible depuis Toque. Vérifier la compatibilité du numéro de version et de la signature avant de remplacer une installation. Ne pas désinstaller l’appli pour résoudre un conflit de signature sans avoir sauvegardé les données.
- Utiliser uniquement le fichier `Toque-personal-Connect-…apk` de la publication. Cette variante est incompatible avec le Smart.

## Essayer un import

Dans **Réglages → Recettes → Mes recettes**, choisir **Importer une recette du web ou coller du texte**. Le même bouton figure dans une nouvelle recette vide. Coller l'adresse HTTPS finale d'une recette publique, de la forme `https://www.cookomix.com/recettes/nom-de-la-recette/`. Appuyer sur **Aperçu**. Le robot télécharge lui-même la page, sans compte Toque, sans jeton IA et sans en-tête d'identification Toque ajouté par l'importateur.

Si BAE fonctionne sur le même Connect, essayer exactement la même URL, au même moment et sur le même Wi-Fi. Relever le message affiché dans Toque.

- Un code HTTP 3xx indique une redirection. Copier l'adresse finale après ouverture dans le navigateur. Les redirections ne sont pas suivies.
- Un code 403 indique un refus du serveur ou d'un intermédiaire. Un 429 invite à attendre avant de réessayer.
- En cas d'erreur TLS, vérifier la date du robot et la chaîne de certificats. En cas d'erreur réseau, vérifier le Wi-Fi et la résolution du nom.
- Une page reçue sans recette lisible peut être dépourvue de données JSON-LD Recipe ou afficher une page intermédiaire. Les pages sont limitées à 3 Mio. Les photos sont facultatives et limitées aux adresses de photos du site de la recette.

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

Comparer chaque proposition avec l'original. Dans cet exemple, la première ligne propose une pesée, la deuxième un réglage à vérifier, et les deux dernières restent manuelles. « Vitesse cuillère » devient vitesse 1 en sens inverse, « vitesse pétrin » le programme Pétrir. « Varoma » devient le programme Vapeur seulement si une étape précédente pose le Varoma sur le bol et si au moins 500 g d'eau, de bouillon, de vin ou de bière y ont été pesés. Sinon l'étape reste manuelle, car la lame immobile laisserait brûler le contenu. « Placez l'oignon dans le bol et hachez 5 s/vitesse 5 » devient deux étapes. Les autres expressions composées, vitesses fractionnaires, modes ambigus ou réglages incompatibles restent en texte. Aucune conversion automatique de turbo. Pas de pesée proposée pour un ingrédient mis dans un saladier, une casserole ou le Varoma. Vérifier aussi les portions, les quantités, le remplissage et l'accessoire. Les sections d'étapes sont aplaties et le texte collé peut nécessiter une correction des ingrédients.

**Modifier** ouvre l'éditeur de Toque. Seul **Enregistrer** écrit la recette. Le lien figure dans les notes. Si le lien est déjà connu, choisir de conserver, de créer une copie ou de remplacer la recette. Pour du texte collé, la détection utilise le titre et les étapes. La photo cochée est récupérée après la sauvegarde. Tester une annulation, un doublon et une réouverture hors ligne. Une page privée n'est pas prise en charge. Les autres sites sont décrits dans *Importer depuis un site*.

## Contrôles ajoutés pendant la cuisson

Ils sont dans le processus machine et fonctionnent sans réseau, sans navigateur et sans IA. Essayés sur la base simulée seulement.

- **Mesure trop ancienne.** Changer la vitesse, la température, le sens ou la durée en marche exige une mesure de moins de 800 ms, comme un démarrage. Un refus laisse le programme tel quel et Stop reste disponible.
- **Processus interrompu.** Si le service machine ne répond plus, l'écran affiche « État inconnu ». S'il redémarre alors qu'un programme tournait, l'alerte « Cuisson interrompue » bloque tout départ jusqu'à l'acquittement sur le robot, même après un redémarrage du robot.
- **Eau avant vapeur.** Sous 300 g, ou sans poids fiable, Toque demande de vérifier l'eau sur le robot avant ce départ. La balance ne sait pas si elle pèse de l'eau. La notice demande 1 litre.
- **Enchaînements.** Une étape attend un appui si elle chauffe plus que la précédente, accélère au-delà de la vitesse 3, change d'accessoire ou reste à vérifier, même si la confirmation des réglages importés est coupée. Règle et scénarios d'essai repris de [davidcrte, lot 2](https://github.com/davidcrte/MrCuisineVibeConnect/pull/2).

Trois indicateurs de chauffe anormale sont **observés sans effet** : chauffe active sans demande pendant 8 s, dépassement de plus de 15 °C qui monte encore, bol à 150 °C pendant 2 s. Ils s'écrivent dans le journal (« observation, sans effet »). Les seuils viennent de [davidcrte](https://github.com/davidcrte/MrCuisineVibeConnect/commit/39cbb3f) et n'ont jamais été mesurés : ne pas provoquer de surchauffe pour les essayer.

## Utiliser le Raspberry

1. Dans les réglages de l'assistant IA, activer **Traitement cloud**, qui autorise les requêtes réseau. Ouvrir **CLIProxyAPI · API personnelle**. Le Raspberry doit déjà proposer une API compatible Chat Completions.
2. Saisir l'adresse de base avec son port et son éventuel chemin. Le suffixe `/v1` est normalisé. Ne pas ajouter `/chat/completions`. Préférer HTTPS avec un certificat reconnu par Android 6. L'option HTTP local se limite aux IPv4 privées et aux noms en `.local`. Le jeton y circule en clair. Vérifier que le robot résout effectivement le nom.
3. Saisir le jeton seul, puis **Enregistrer et tester les modèles**. Choisir un alias retourné par `GET /v1/models` et enregistrer. Si la liste est indisponible, saisir l'alias manuellement. Le test enregistre la destination et sélectionne ce fournisseur pour le texte. Un alias ne garantit aucune mémoire de conversation.
   Le format JSON attendu est envoyé dans `response_format` et dans la consigne, car un agent (Hermes par exemple) peut ignorer ce champ.
4. Essayer une recherche, une recette et un rangement des courses. Vérifier la réception des demandes sur le Raspberry sans journaliser les clés. Tester un alias inconnu, une clé refusée et une coupure réseau. Les demandes de texte ne basculent pas vers un autre fournisseur.

Le jeton est chiffré avec le Keystore, lié à l'adresse et supprimé lors d'un changement d'adresse. Les redirections sont désactivées. Pour le retirer, utiliser **Supprimer la clé**. Pour revenir au fonctionnement antérieur, changer le fournisseur de texte. La voix et les images gardent leurs propres fournisseurs. Les laisser désactivées si aucun appel externe n'est souhaité. Vérifier également la destination choisie par CLIProxyAPI sur le Raspberry.

## Suivi sur iPhone et Android

Sur le même Wi-Fi privé, ouvrir **Appairer un téléphone** sur le robot, puis **Android ⇄ Web**. Scanner le grand QR avec l'appareil photo et ouvrir le lien dans Safari ou Chrome. Chaque appareil utilise un nouveau QR valable deux minutes et à usage unique. L'application Toque Compagnon conserve son propre appairage Android.

La page locale en français présente le poids, la température, la recette, l'étape, le temps restant, les minuteurs et les alertes disponibles. Par défaut, la session est en lecture seule. Sur le robot, lever cette restriction pour permettre la pause et l'arrêt lorsque l'état le permet. Le lancement et la reprise restent sur le robot. Une commande non confirmée nécessite de vérifier le robot. Après une coupure ou une mise en veille, attendre un état actualisé.

Le navigateur conserve la session dans l'onglet pendant au plus 24 h. Révoquer un appareil dans la liste des téléphones. Le serveur du compagnon utilise HTTP en clair. Limiter cet usage à un réseau de confiance et ne jamais ouvrir le port sur Internet.

Sans appareil photo, ouvrir l'adresse affichée sous le QR et taper les six chiffres. Cinq essais faux annulent le code.

## Gérer les recettes depuis un navigateur

L'onglet **Recettes** de la même page cherche, filtre et montre les recettes, avec photos et notes. Tout navigateur relié peut lire. Pour écrire, toucher sur le robot **Gérer mes recettes : refusé** sous le navigateur, dans la liste des téléphones. Ce droit ne lance, ne reprend et ne règle jamais la machine.

- **Modifier.** Une recette personnelle se modifie en place. Les autres passent par **Ma version**, une copie que les synchronisations ne touchent pas. Un réglage nouveau ou changé est à vérifier sur le robot avant son premier lancement.
- **Conflit.** Si la recette a changé entre-temps, rien n'est écrasé. Le brouillon reste dans le navigateur et peut être enregistré à part. Une recette en cuisson ou ouverte sur le robot refuse l'écriture.
- **Importer.** Un lien ou un texte collé donne un aperçu, sans rien enregistrer. Si la recette existe déjà, choisir de conserver, copier ou remplacer. C'est le robot qui lit la page, sans aucun identifiant. Voir les sites lus plus bas.
- **Corbeille.** Elle accepte seulement les recettes personnelles et se restaure avec note, favori et photo. Une suppression faite sur l'écran du robot reste définitive.

Pour essayer la page sans robot : `bash gradlew :core:companionDemo --console=plain`, puis les commandes `web` et `web-recipes`.

## Importer depuis un site

Le même champ accepte un lien, un texte collé ou quelques mots à chercher, sur le robot et dans le navigateur.

| Site | Lien | Recherche |
|---|---|---|
| Cookomix, Yummix | oui, avec les réglages Thermomix | oui, page par page |
| Marmiton | oui | première page seulement, son robots.txt ferme les suivantes |
| 750g, CuisineAZ | oui | non, leur robots.txt la ferme |
| Espace Recettes Thermomix | non, le site renvoie vers une page d'information Vorwerk | non |
| Autres | coller le texte | |

Essais du 1er janvier 2027 : deux à quatre recettes publiques par site, avec leur photo. Un site peut changer ses pages : coller le texte reste toujours possible.

- Une recherche envoie les mots tapés aux sites concernés. Un résultat n'est qu'un lien : rien n'est copié avant **Enregistrer**. L'adresse d'origine reste dans les notes.
- Seules les pages de recette et les photos de ces sites sont lues, en HTTPS, sans redirection, avec une taille et un délai limités. Aucun script de la page n'est exécuté.
- Les réglages écrits en entier sont reconnus (durée, température, vitesse, sens inverse, pétrin, cuillère ou mijotage). Cuillère et mijotage donnent vitesse 1 en sens inverse. Quand la recette fait insérer le fouet, ses limites s'appliquent jusqu'à son retrait.
- Panier, Varoma sans eau pesée, four, poêle, « feu doux », vitesses décimales et réglages doubles restent manuels.

## Adapter une recette importée avec l'IA

Après un import, sur le robot ou dans le navigateur, Toque signale les étapes dont il n'a pas reconnu le réglage. **Adapter au Connect** les confie à l'API personnelle réglée plus haut, et à elle seule, même si un autre fournisseur sert au texte. Partent ces étapes, les ingrédients et les portions, rien d'autre.

- Les réglages reconnus, les ingrédients et les portions ne changent jamais. Four, poêle et réfrigérateur restent des actions manuelles et ne sont pas envoyés.
- La réponse est refusée en entier si une étape manque, est ajoutée ou déplacée, si un ingrédient ou une quantité change, si l'IA propose de mixer sans que le texte le demande, ou si le Connect refuse un réglage. Le brouillon reste alors tel quel.
- Chaque proposition s'affiche à côté du texte d'origine, avec sa raison. Ce texte est aussi gardé dans les notes de la recette.
- La recette enregistrée reste une recette IA, y compris copiée ou modifiée : chaque réglage est à vérifier sur le robot et les étapes ne s'enchaînent pas.

Le contrôle des ingrédients compare des mots. Il ne remplace pas une relecture.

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

Les poussées sur `personal` et les demandes de fusion vers cette branche déclenchent les tests et la compilation de débogage. Le canal installable vise la [dernière publication de themaluxis/Toque](https://github.com/themaluxis/Toque/releases/latest). La version officielle affichée est informative. La branche principale contient encore le workflow de publication officiel. Conserver `upstream` comme référence directe et vérifier les réglages Actions avant de mettre à jour le miroir.

Pour diffuser une nouvelle version, augmenter `versionName` à quatre nombres et `versionCode` dans `app/build.gradle.kts`, valider les tests de la branche et pousser le commit sur `personal`. Le quatrième nombre correspond à la révision personnelle. Une fois la diffusion décidée, créer et pousser un tag annoté correspondant exactement à la version. Exemple pour la révision suivante, après avoir augmenté le code à 30 et la version à 0.17.0.4.

```bash
git switch personal
git tag -a v0.17.0.4 -m "Résumé des changements à afficher sur le robot"
git push origin refs/tags/v0.17.0.4
```

Le job `publish-connect` vérifie le tag et son appartenance à la branche, exécute les tests de mise à jour, compile la variante de publication et contrôle le paquet Android, le certificat, les numéros et la variante Connect. Il crée ensuite une publication stable avec un seul APK et le texte du tag. Les premiers 280 caractères sur quatre lignes au maximum sont affichés par Toque.

La clé est distribuée publiquement par le projet. Sa présence ne garantit pas la provenance. Utiliser uniquement le dépôt de confiance. Pour revenir à un code connu, reconstruire le dernier état validé avec des numéros supérieurs et la même clé, puis le publier comme une nouvelle révision.

Relever sur le même Connect avec le même catalogue le temps de démarrage à froid, la latence de recherche, les saccades, la mémoire et le délai d'import. Conserver les conditions Wi-Fi, répéter les mesures et comparer les médianes avant de conclure à un gain.

## Provenance

- Lecture JSON-LD adaptée de [BAE Cuisine](https://github.com/rhaiza93/bae-cuisine/tree/6c9b6c1e6401c2e0b6f551b0bba3ddf7ca95c764), [licence MIT](cook0-LICENSE.txt).
- Découpage du texte adapté de [Camybrith Cooking](https://github.com/Tidusneo/camybrith-cooking/tree/99b4ebcf070a912648e7a08b48f663c6b04b4fd3), [licence MIT](camy-LICENSE.txt).
- Lecture des sections, des phrases et des variantes « (TM31 : …) » adaptée de `WebRecipe.kt` du même dépôt Camybrith Cooking, même licence. Les notations ont été comparées aux tests Cookomix de [scaule/camybrith-cooking](https://github.com/scaule/camybrith-cooking), sans reprise de code.
- [MonsieurCuisineCustom](https://github.com/MennelSari/MonsieurCuisineCustom/tree/2c909bf30d2b18e7f73195cf721eb01ba5530649) étudié pour le parcours d'import. Les limitations et les contrôles du Connect proviennent des profils de Toque.
