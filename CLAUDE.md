# CYRAVA — consignes pour les sessions Claude

Règles du projet et répartition des rôles (Claude uniquement depuis le 20/11/2026) : voir
`AGENTS.md` et `ARCHIVE.md` (les anciennes branches et versions sont des archives en lecture seule). Agents Claude du projet : `.claude/agents/relecteur-securite.md` et `verificateur.md`.

## Conditions de travail de l'utilisateur

- Le propriétaire travaille depuis son **téléphone Android** (Samsung S23 FE) et, depuis le 15/12/2026,
  aussi depuis un **PC Windows** (CodeMagic dans le navigateur, `adb` : logcat et `uiautomator dump`).
  Une action sur PC peut donc lui être proposée, mais toujours avec une solution depuis le téléphone
  quand elle existe. Ne pas déclencher de fenêtre d'approbation (modification d'environnement, saisie de secret…).
- Depuis le 12/12/2026, le travail se fait avec Claude **dans le chat** (plus Claude Code) : la session ne peut
  en général ni lancer Gradle ni télécharger le SDK Android. Écrire alors « non compilé, vérifié seulement à la lecture ».
- Toujours répondre en **français**, avec des mots simples et sans jargon de développement ;
  les sous-agents aussi.
- Donner des points d'étape courts et répondre aux questions posées avant de continuer le travail.
- Naviguer sur le site GitHub depuis le téléphone est très difficile : pour chaque action à faire
  sur GitHub ou CodeMagic, donner l'adresse (URL) complète et cliquable de la page exacte.

## Ne jamais valider son propre code par défaut (demande du 11/12/2026)

Ne jamais dire « c'est bon », « ça marche » ou « tu peux fusionner » sans preuve. Pour chaque
réponse technique (code, correction, pull request, réglage) :

1. **Hypothèses** : lister ce qu'on a supposé.
2. **Niveau de confiance** : faible, moyen ou élevé, avec la raison.
3. **Échecs possibles** : donner au moins 3 façons dont le code peut échouer.
4. **Tests contradictoires** : proposer les tests qui prouveraient qu'on a tort.
5. **Non vérifié** : signaler explicitement ce qui n'a pas pu être vérifié.

En cas de doute, le dire clairement. Ces points restent courts et en mots simples.
Exception pour le point 5 : ne jamais écrire qu'une modification n'a « pas été essayée sur le
téléphone » (règle de sécurité ci-dessous) ; le propriétaire fait lui-même ces essais.

## Méthode contre les erreurs et les raccourcis (demande du 13/12/2026)

- **Vérifié ou supposé : toujours le dire.** Une chose est « vérifiée » seulement si une commande,
  un test, un fichier ou une documentation l'a montrée. Sinon, elle est « supposée ».
- **La preuve finale, c'est CodeMagic.** Ne jamais annoncer « corrigé » avant que le propriétaire ait
  lancé le workflow CodeMagic « CYRAVA - tests et APK de verification » (tests + lint + APK) et qu'il
  soit vert sur le bon commit. Toujours donner le numéro court du dernier commit.
- **Si Gradle ne peut pas tourner** dans la session (pas de SDK Android, réseau bloqué) : le dire et
  écrire « non compilé, vérifié seulement à la lecture ». Dans ce cas, relire en entier chaque fichier
  modifié et vérifier les imports, les noms et paramètres des fonctions, et les 4 fichiers `strings.xml`.
- **Ne jamais inventer une fonction ou une option.** Avant d'utiliser une API Android ou d'une
  bibliothèque, vérifier qu'elle existe dans la version utilisée (`gradle/libs.versions.toml`), avec la
  documentation officielle ou le code existant. Au moindre doute, chercher sur le web.
- **Un bug se corrige à partir d'une preuve**, pas d'une impression : log CodeMagic (demander au
  propriétaire les 30 à 50 dernières lignes), diagnostic ou historique de l'appli. Quand c'est possible
  (surtout dans `core/`), écrire d'abord un test JUnit qui échoue, puis corriger jusqu'à ce qu'il passe.
- **Chercher la vraie cause.** Ne pas s'arrêter à la première explication plausible : vérifier qu'elle
  explique tous les symptômes, et chercher (`grep`) les autres endroits du code touchés par le même problème.
- **Relire tout le diff avant de rendre**, en cherchant activement au moins 3 bugs, comme si c'était le
  code de quelqu'un d'autre. Comparer avec le commit de départ (`git diff origin/main...HEAD`, en plus de
  `git diff`) : une fois les modifications enregistrées, `git diff` seul n'affiche plus rien.
- **Relecture indépendante** pour les changements importants : agents `verificateur` et
  `relecteur-securite`, CodeRabbit sur la pull request, ou une nouvelle conversation qui ne voit que le diff.
- **Un sujet par session.** Si la conversation devient longue, conseiller d'en ouvrir une nouvelle.
- **Une erreur découverte se signale tout de suite**, même si elle vient d'une réponse précédente :
  dire ce qui était faux et ce que ça change.

## Règles de sécurité non négociables

- Aucune permission `INTERNET`, aucune télémétrie, aucun SDK publicitaire : rien ne sort du
  téléphone, sauf un fichier que l'utilisateur partage lui-même.
- L'appli ne clique **jamais** sur une acceptation, un achat ou un abonnement. En cas de doute,
  elle ne clique sur rien.
  Seule exception, validée par le propriétaire le 18/11/2026 : « Autoriser la sélection » (formule exacte, fixée dans le code) quand tous les interrupteurs ont été vus et sont refusés (`core/.../SelectionConfirm.kt`).
  Étendue le 09/12/2026 par le propriétaire, aux mêmes conditions, à « Accepter les choix » / « Accepter la sélection » (formules exactes du même fichier). Jamais « Tout accepter ».
- Un fichier de règles importé ne doit jamais pouvoir introduire une acceptation
  (`core/.../RulesValidator.kt`), et rien de ce qu'il contient n'est exécuté.
- Seules les applis cochées sont lues ; les champs de saisie et de mot de passe jamais ; le texte
  de l'écran n'est enregistré que dans les fichiers de diagnostic.
- Jamais de statistique inventée, jamais de refus annoncé « vérifié » sans observation : la fermeture
  d'une fenêtre ne prouve rien (statut `UNVERIFIED`), un interrupteur d'état inconnu n'est jamais compté comme désactivé : le résultat est `PARTIAL` si une partie a été
  vérifiée, sinon `IMPOSSIBLE` ou « à terminer à la main » (`HANDED_OVER`) selon le réglage.
- Les fichiers de diagnostic et l'historique du propriétaire ne sont jamais publiés dans le dépôt (07/12/2026).
  Seule exception, décidée le 19/12/2026 : les captures nettoyées du 10/12 déjà présentes dans
  `core/src/test/resources/` (sans adresse IP, mail ni historique de navigation) sont gardées pour les tests.
  Pour toute nouvelle capture, refaire la fenêtre à la main dans un test, sans copier le fichier.
- Ne jamais écrire qu'un test a eu lieu sur un vrai téléphone s'il n'est pas consigné dans
  `docs/essais-reels.md` (essais faits par le propriétaire, depuis le 22/11, à partir de l'historique de l'appli).
  Tout ce que Claude vérifie lui-même reste simulé (tests JUnit, diagnostics rejoués).
- **Ne jamais écrire qu'une modification n'a « pas été essayée / testée / vérifiée sur le téléphone »**
  (« aucun essai sur téléphone », « pas encore vérifié sur le téléphone », « not yet tried on a phone »…),
  ni dans le code, ni dans la doc, le journal des versions, les commits, les pull requests ou les réponses.
  Le propriétaire essaie lui-même chaque version sur son téléphone après chaque correction (demande du 07/12/2026).
  Pour la dernière modification, ne rien dire de l'essai sur téléphone : décrire seulement les tests automatiques.

## Le projet

- `core/` : moteur de décision en Kotlin pur, testé avec JUnit (aucune dépendance Android).
- `app/` : appli Android (Compose, Material 3). `demo/` : appli de test (WebView) pour l'émulateur.
- Vérification complète : `./gradlew test :app:lintRelease :app:assembleRelease`.
  Il faut le SDK Android : lancer une fois `bash scripts/installer-sdk-android.sh` (environ une
  minute ; il faut un accès réseau à `dl.google.com`, que la session du chat n'a en général pas). Sans ce serveur, seul
  `./gradlew :core:test` reste possible avec un projet Gradle séparé, et la CI fait le reste.
- **Protection des dépenses GitHub Actions** : aucun job ne doit démarrer sans l'entrée `authorize_paid_usage` explicitement réglée sur `true` pour cette exécution. Elle est obligatoire et vaut `false` par défaut dans tous les workflows. Ne jamais l'activer à la place du propriétaire ; une demande générale de compilation/test/correction ne vaut pas accord de dépense. Seule une demande explicite d'utiliser le budget payant pour l'exécution concernée autorise son activation. Le budget Actions reste limité à 5 $ avec arrêt automatique et alertes. Le budget est global au compte ; cette garde protège les workflows de ce dépôt.
- CI : CodeMagic (`codemagic.yaml`, tests + lint + APK, **lancé à la main** par le propriétaire) ; GitHub Actions, uniquement sur lancement manuel et après autorisation explicite par exécution (`authorize_paid_usage: true`), sinon tous les jobs sont ignorés. Numéro de version dans `gradle.properties` (`cyrava.version`),
  `.github/workflows/build.yml` et `e2e.yml` (émulateur, script
  `.github/scripts/e2e.sh` à tenir à jour quand un texte de l'interface change).
- Publication : APK signé par le workflow CodeMagic « CYRAVA - APK signé avec ma clé (manuel) », lancé
  à la main par le propriétaire avec sa clé personnelle rangée dans CodeMagic, puis Release créée à la
  main sur GitHub (marche à suivre : README, section 11). Le workflow GitHub « Publication » n'est plus utilisé. Sans clé, seuls des APK de test (« 📱 Application — APK de test (compilation) ») sont produits. Ne jamais
  réintroduire de secret ou de droit d'écriture dans `build.yml` / `e2e.yml`.
- **Langues de l'appli** : français (`res/values`), anglais (`values-en`), espagnol (`values-es`) et allemand (`values-de`). Tout texte visible ajouté ou modifié doit l'être dans les **4 fichiers** `strings.xml`, et les documents qui citent les langues de l'appli (README, CONTRIBUTING, fiche testeurs, en anglais et en français) doivent rester à jour. La documentation, elle, reste en anglais et en français seulement.
- Messages de commit en français. Pas de pull request sans demande explicite.
