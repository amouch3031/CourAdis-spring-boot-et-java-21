# CoursAdis en Java

© 2026 Anas_Mouch

Application web locale de gestion des cours particuliers à distance. Un élève peut choisir une matière, réserver une séance, consulter ses crédits et retrouver ses bilans. Les professeurs gèrent leur emploi du temps et le suivi de leurs élèves. L’administration gère les comptes et le catalogue.

## Comptes et affichage

À l’inscription, choisis **Élève** ou **Professeur**. L’application attribue un numéro pour distinguer les comptes d’un même rôle. Un professeur voit par exemple **Élève 1** dans sa liste et un élève peut rechercher **Professeur 1**. Le profil permet de modifier l’adresse de connexion, le niveau ou les matières selon le rôle. La connexion Google ne copie ni le prénom ni le nom du compte Google.

Les colonnes historiques `first_name` et `last_name` stockent le rôle en français et le numéro affiché. L’import initial attribue un numéro par rôle dans l’ordre des comptes. Les inscriptions suivantes utilisent l’identifiant généré par la base. L’adresse e-mail reste nécessaire à la connexion. Pour préserver la confidentialité, évite de saisir des noms dans une présentation libre, un bilan ou un fichier joint.

Dans [Utilisateurs](http://127.0.0.1:8080/admin/utilisateurs), un administrateur peut rechercher un compte par son libellé ou son e-mail et filtrer par rôle et par statut. Le site principal (port 8080, base `couradis`) et la démonstration (port 8081, base `couradis_demo`) gèrent des comptes indépendants, même si les adresses sont identiques.

Pour vérifier une suspension, ouvrir le même site dans deux fenêtres, une normale pour l’administrateur et une privée pour un élève de test. Cliquer sur **Suspendre** et confirmer. Dans la fenêtre de l’élève, ouvrir **Crédits**. Le site affiche le message de suspension. Après **Réactiver**, l’élève doit se reconnecter pour retrouver ses crédits et ses cours. L’administrateur ne peut pas suspendre son propre compte.

## Installation sous Windows

1. Installer le JDK 21, Maven 3.9 et XAMPP dans `C:\xampp`.
2. Depuis le dossier du projet, compiler avec `mvn package` ou `Compiler.cmd`.
3. Démarrer MySQL dans XAMPP sur le port 3306. Le script suppose un accès root local sans mot de passe.
4. Sur une installation vierge, lancer `Installer-XAMPP.cmd` une seule fois. Il crée les bases `couradis` et `couradis_demo` et génère des identifiants locaux. Il refuse les tables ou comptes SQL déjà présents.
5. Pour découvrir les trois rôles, lancer `Demonstration.cmd` puis ouvrir [la démonstration](http://127.0.0.1:8081/connexion).
6. Pour le site principal, lancer `Lancer.cmd` puis ouvrir [la connexion](http://localhost:8080/connexion). Utiliser `admin@coursadis.test` et `Acces-Admin.cmd` pour copier le mot de passe initial sur le poste d’installation. Le modifier dans le profil.

## Cours PDF et comptes rendus

Dans **Élèves → Voir le suivi**, le professeur retrouve les séances de cet élève. Dès la confirmation et pendant la séance, sélectionner **Publier un cours PDF**, saisir le titre, joindre un fichier PDF de 3 Mo maximum et confirmer. Sur une séance terminée, ouvrir sa fiche pour publier d’autres supports. Chaque publication envoie une notification à l’élève. Le lien de téléchargement est privé. Une annulation retire l’accès au document dans l’application.

Une fois l’heure de fin passée, ouvrir la fiche depuis **Mes cours → Historique** ou depuis **Ressources → Comptes rendus des séances**. Si la fiche professeur était déjà ouverte, la recharger. Choisir **Rédiger le compte rendu**, renseigner le contenu et, si besoin, les progrès, difficultés et conseils. Une modification met à jour le même compte rendu et prévient l’élève.

L’élève retrouve les supports dans **Ressources → Cours PDF** ou sur la fiche de la séance. Il peut ouvrir **Lire le compte rendu** dans son carnet. Les pages élève concernées s’actualisent toutes les 12 secondes lorsqu’elles sont visibles. La vérification se met en pause après cinq minutes sans interaction et reprend à la prochaine activité ou au retour sur l’onglet.

## Démonstration en classe

Double-cliquer sur `Demonstration.cmd`. Le navigateur ouvre [le choix des rôles](http://127.0.0.1:8081/connexion). Choisir **Élève**, **Professeur** ou **Administrateur**. Aucune saisie n’est nécessaire. Dans le bandeau supérieur, **Changer de rôle** (icône de groupe sur petit écran) ramène au choix des rôles. Pour garder deux espaces ouverts, utiliser une fenêtre normale et une fenêtre privée.



Les changements persistent dans `couradis_demo` après redémarrage. Ne saisir aucune donnée personnelle dans ces espaces publics. Les deux autres professeurs de démonstration utilisent la connexion manuelle et le code public de démonstration défini à l’installation dans la propriété `couradis.code-public`. Les comptes de l’application principale restent dans `couradis`.

| Compte | Utilisation |
| --- | --- |
| `eleve@coursadis.test` | Réserver, acheter des crédits, consulter les bilans et les notes |
| `prof@coursadis.test` | Proposer des séances de mathématiques et d’informatique |
| `prof2@coursadis.test` | Enseigner les sciences |
| `prof3@coursadis.test` | Enseigner les langues |
| `admin@coursadis.test` | Administrer les comptes, les matières, les offres et les réservations |

1. Ouvrir **Crédits** avec le compte élève. Comparer le solde total et le solde disponible. Simuler un achat.
2. Dans **Professeurs**, choisir Mathématiques puis **Voir les créneaux** de Professeur 1. Réserver une séance et vérifier que le solde disponible diminue.
3. Comme Professeur 1, ouvrir **Mes cours**, puis **En attente**. Confirmer la demande. L’élève peut alors accéder à la séance.
4. Annuler avant le début pour vérifier le remboursement. Les appels vidéo ouvrent un service externe. Les paiements sont simulés.
5. Dans **Mes cours** puis **Historique**, ouvrir le dernier cours de mathématiques terminé. Rédiger un bilan puis publier une évaluation avec une pièce jointe. Revenir dans **Ressources** côté élève et consulter la note.
6. Ouvrir le compte administrateur et vérifier les statistiques. Ajouter une offre ou masquer une matière. Les bilans, les documents privés et les liens vidéo ne sont pas accessibles à l’administration.

## Compte Gmail et connexion Google

Une adresse Gmail fonctionne dans le formulaire d’inscription habituel. Utiliser un mot de passe propre à CoursAdis. La messagerie Google et son mot de passe ne sont jamais nécessaires pour ce mode local.

Pour activer le bouton officiel **Continuer avec Google** dans l’application principale, suivre le [guide Google Identity Services](https://developers.google.com/identity/gsi/web/guides/get-google-api-clientid).

1. Créer ou sélectionner le projet dans [Google Cloud](https://console.cloud.google.com/auth/clients), renseigner la page de consentement et créer un client OAuth de type **Application Web**. En mode test, autoriser les comptes de test dans Audience.
2. Enregistrer les origines JavaScript `http://localhost` et `http://localhost:8080`. L’application reçoit la réponse dans le navigateur puis l’envoie au serveur avec la protection CSRF de Spring.
3. Dans `config/google.properties`, remplacer la valeur de `coursadis.google-client-id` par le seul identifiant public qui se termine par `.apps.googleusercontent.com`. On peut aussi définir `COURSADIS_GOOGLE_CLIENT_ID` dans l’environnement du lanceur. Aucun secret client n’est demandé.
4. Redémarrer CoursAdis, puis utiliser [localhost](http://localhost:8080/connexion). Le bouton nécessite Internet et une configuration valide. Il reste masqué tant que l’identifiant manque.

Pour lier un compte existant, se connecter une fois avec le mot de passe CoursAdis et utiliser **Mon profil → Connexion Google** avec la même adresse. Un premier accès Google sur la page de connexion crée un compte élève. Pour enseigner, sélectionner **Professeur** sur la page d’inscription avant d’utiliser Google. Les comptes créés par Google peuvent définir leur mot de passe local dans le profil.

## Données dans XAMPP

L’application principale utilise uniquement `couradis` pour les lectures et écritures courantes. L’installation neuve crée un administrateur et le catalogue. Cela empêche la reprise automatique des anciens comptes. Le mécanisme historique de `Donnees.java` reste disponible sur un schéma sans aucun utilisateur. Il lit alors `coursadis.sqlite3` en lecture seule si présent et importe les 19 tables métier en une transaction. Les sessions expirent à l’arrêt du serveur.

Le schéma SQL contient aussi `accounts_google` pour les associations Google et `learning_document_part` pour les fichiers qui dépassent 256 Kio. Le téléchargement reconstitue les documents après contrôle des droits. Les trois vues sont `vue_cours`, `libres` et `ressources`.

Sauvegarder régulièrement `couradis` via l’onglet **Exporter** de phpMyAdmin. Les anciennes sauvegardes SQLite restent des instantanés du transfert. Ne distribuer ni la base locale, ni les sauvegardes, ni les identifiants de connexion.

## Lire le projet

Le code est dans `src/main/java/ma/coursadis`. Les écrans Thymeleaf se trouvent dans `src/main/resources/templates`. Les couleurs et les règles d’adaptation au mobile sont regroupées dans `static/style.css` sous le même dossier de ressources.

| Fichier ou groupe | Responsabilité |
| --- | --- |
| `CoursAdis.java`, `Donnees.java` | Démarrage, import de la base ou création des exemples |
| `Securite.java`, `Google.java`, `MotDePasse.java`, `Utilisateur.java` | Connexion, rôles et compatibilité avec les comptes existants |
| `ComptesController`, `TableauController`, `CoursController`, `GestionController`, `SuiviController` | Réception des formulaires et préparation des écrans |
| `Planning.java` | Créneaux, réservations, confirmations, annulations et fin des cours |
| `Portefeuille.java` | Achats simulés, solde et crédits disponibles |
| `ProfilPedagogique.java` | Calcul de la catégorie à partir des résultats et du suivi |
| `Base.java`, `schema-mariadb.sql` | Requêtes paramétrées, tables, contraintes et vues de la base SQL |

Les contrôleurs reçoivent les demandes HTTP. Les règles qui concernent plusieurs écrans sont regroupées dans des services. Une transaction évite de valider seulement une partie d’une réservation ou d’un achat. Les dates sont enregistrées en UTC et affichées à l’heure de Casablanca.

Le modèle métier reprend celui des diagrammes UML. Cette version utilise Spring MVC, Spring Security, Thymeleaf et JDBC. La structure des tables et les noms des statuts sont conservés pour permettre l’import. Le rapport de la première version décrit l’implémentation Django.

## Vérifier les règles

Exécuter `mvn test` depuis ce dossier, ou `mvn package` pour lancer les tests puis recréer `target/coursadis.jar`. Les tests de `src/test/java/ma/coursadis/` utilisent des bases SQLite isolées. La suspension est aussi vérifiée après deux démarrages sur un même fichier temporaire. Ils couvrent notamment les droits, les chevauchements, le solde, les doublons, l’expiration, la notation et le téléchargement privé.

## Interface et ressources

Les vues Thymeleaf se trouvent dans `src/main/resources/templates`. Le cadre de navigation est dans `cadre.html`, les pages de connexion et d’inscription partagent `acces.html`. La présentation et les interactions sont regroupées dans `static/style.css` et `static/app.js`.

Les polices [Inter](https://fontsource.org/fonts/inter/about) et [Fraunces](https://fontsource.org/fonts/fraunces/about) sont intégrées à la feuille de style pour fonctionner hors ligne. Leurs licences et celle des icônes Lucide sont dans `src/main/resources/static`. On y trouve aussi le logo et les illustrations de l’application dans `logo.svg`, `manuels.svg` et `geometrie.svg`.
