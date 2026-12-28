package ma.coursadis;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.sql.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.stereotype.Component;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

@Component
public class Donnees implements ApplicationRunner {
    private final Base db;
    private final PasswordEncoder mots;
    private final Portefeuille portefeuille;
    private final ProfilPedagogique profils;
    private final String source;
    @Value("${coursadis.invite:}") private String invitation;

    public Donnees(Base db, PasswordEncoder mots, Portefeuille portefeuille, ProfilPedagogique profils,
                   @Value("${coursadis.source}") String source) {
        this.db = db;
        this.mots = mots;
        this.portefeuille = portefeuille;
        this.profils = profils;
        this.source = source;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) throws Exception {
        if (db.nombre("SELECT count(*) FROM accounts_user") != 0) return;
        if (!source.isBlank() && Files.isRegularFile(Path.of(source))) importer(Path.of(source));
        else if (!db.compatibleMySQL() || !invitation.isBlank() || source.isBlank()) demonstration();
        else System.out.println("Base vide. Créez un compte depuis la page d’inscription.");
    }

    // Une seule lecture de la base d’origine. Les sessions Django ne sont jamais reprises.
    private void importer(Path fichier) throws SQLException {
        List<String> tables = List.of("accounts_user","accounts_student","accounts_teacher",
                "lessons_subject","lessons_teachersubject","lessons_availability","lessons_course","lessons_booking",
                "billing_offer","billing_purchase","billing_payment","billing_coursecredit","accounts_notification",
                "learning_studentprofile","learning_coursereport","learning_document","learning_exercise",
                "learning_practicalsheet","learning_evaluation");
        var numeros = new HashMap<String,Integer>();
        try (var origine = DriverManager.getConnection("jdbc:sqlite:" + fichier.toAbsolutePath().toUri() + "?mode=ro")) {
            origine.setAutoCommit(false);
            for (String table : tables) {
                try (var q = origine.createStatement(); var r = q.executeQuery("SELECT * FROM " + table + (table.equals("accounts_user") ? " ORDER BY id" : ""))) {
                    int taille = r.getMetaData().getColumnCount();
                    var colonnes=new ArrayList<String>();
                    for (int i=1;i<=taille;i++) {
                        String nom=r.getMetaData().getColumnName(i);
                        if (!nom.matches("[a-z_]+")) throw new SQLException("Colonne source invalide");
                        colonnes.add("`"+nom+"`");
                    }
                    String marqueurs = String.join(",", Collections.nCopies(taille, "?"));
                    while (r.next()) {
                        Object[] valeurs = new Object[taille];
                        for (int i=0; i<taille; i++) valeurs[i] = r.getObject(i+1);
                        if (table.equals("accounts_user")) {
                            String role = r.getString("role");
                            valeurs[r.findColumn("first_name")-1] = Utilisateur.libelleRole(role);
                            valeurs[r.findColumn("last_name")-1] = numeros.merge(role,1,Integer::sum).toString();
                        }
                        if (table.equals("learning_document"))
                            Documents.ajouter(db,r.getInt("id"),r.getString("name"),r.getBytes("content"));
                        else db.modifier("INSERT INTO "+table+" ("+String.join(",",colonnes)+") VALUES ("+marqueurs+")",valeurs);
                    }
                }
            }
        }
        System.out.println("Import terminé. Les comptes existants conservent leur mot de passe.");
    }

    private void demonstration() {
        String secret = invitation.isBlank() ? System.getenv("COURSADIS_DEMO_PASSWORD") : invitation;
        if (secret == null) secret = UUID.randomUUID().toString().substring(0,16);
        String hash = mots.encode(secret);
        compte("admin","admin",1,hash);
        int eleve = compte("eleve","student",1,hash);
        db.modifier("INSERT INTO accounts_student VALUES(?,'Terminale')",eleve);
        int prof = compte("prof","teacher",1,hash);
        int sciences = compte("prof2","teacher",2,hash);
        int langues = compte("prof3","teacher",3,hash);
        for (String nom : List.of("Mathématiques","Physique-Chimie","Anglais","Informatique","Français","Sciences de la vie"))
            db.modifier("INSERT INTO lessons_subject(name,active) VALUES(?,1)", nom);
        enseignant(prof,1,4,"Mathématiques et informatique. Exercices guidés et préparation aux examens.");
        enseignant(sciences,2,6,"Sciences et physique appliquée. Les cours partent d’expériences concrètes.");
        enseignant(langues,3,5,"Ateliers de conversation, de lecture et de rédaction.");
        db.modifier("""
            INSERT INTO billing_offer(name,quantity,price,target,active) VALUES
            ('Découverte',1,100,'new',1), ('Soutien',4,360,'support',1),
            ('Progression',8,680,'progress',1), ('Objectif bac',12,960,'regular',1)
            """);
        portefeuille.acheter(eleve,4,12,new java.math.BigDecimal("960"),UUID.randomUUID().toString());
        for (int jour : List.of(-20,-11,-4,1,3,5)) {
            int matiere = jour == 5 ? 3 : jour == -11 || jour == 3 ? 2 : 1;
            int enseignant = matiere==1 ? prof : matiere==2 ? sciences : langues;
            String etat = jour<0 ? "completed" : jour==5 ? "pending" : "confirmed";
            int plage = plage(enseignant,jour,17);
            int cours = db.inserer("INSERT INTO lessons_course(status,slot_id,student_id,subject_id) VALUES(?,?,?,?)",
                    etat,plage,eleve,matiere);
            var debut=LocalDate.now(Dates.MAROC).plusDays(jour).atTime(17,0);
            db.modifier("INSERT INTO lessons_booking(course_id,requested_at,confirmed_at) VALUES(?,?,?)",
                    cours,Dates.utc(debut.minusDays(2)),etat.equals("pending") ? null : Dates.utc(debut.minusDays(1)));
            if (jour!=5) db.modifier("""
                INSERT INTO billing_coursecredit(delta,created_at,course_id,student_id)
                SELECT -1,confirmed_at,course_id,? FROM lessons_booking WHERE course_id=?
                """,eleve,cours);
            if (jour==-4) {
                db.modifier("""
                    INSERT INTO learning_evaluation(title,description,score,created_at,course_id)
                    VALUES('Fonctions polynômes','Bon raisonnement.',16,CURRENT_TIMESTAMP,?)
                    """,cours);
                db.modifier("""
                    INSERT INTO learning_coursereport(exercises,progress,difficulties,comments,has_progress,needs_support,updated_at,course_id)
                    VALUES('Étude de dérivées','Tableau de variations maîtrisé','Vérifier les bornes','Revoir le second exercice',1,0,CURRENT_TIMESTAMP,?)
                    """,cours);
            }
        }
        profils.actualiser(eleve);
        if (invitation.isBlank() && System.getenv("COURSADIS_DEMO_PASSWORD")==null)
            System.out.println("Mot de passe initial de la démonstration locale (à conserver) : " + secret);
    }

    private int compte(String alias, String role, int numero, String hash) {
        return db.inserer("""
            INSERT INTO accounts_user(email,first_name,last_name,role,password,date_joined,is_active,is_staff,is_superuser)
            VALUES(?,?,?,?,?,CURRENT_TIMESTAMP,1,0,0)
            """,alias+"@coursadis.test",Utilisateur.libelleRole(role),Integer.toString(numero),role,hash);
    }

    private void enseignant(int id, int a, int b, String bio) {
        db.modifier("INSERT INTO accounts_teacher(user_id,bio) VALUES(?,?)",id,bio);
        db.modifier("INSERT INTO lessons_teachersubject(teacher_id,subject_id) VALUES(?,?),(?,?)",id,a,id,b);
        for (int jour=1; jour<=12; jour+=2) plage(id,jour,9+a);
    }

    private int plage(int prof, int jour, int heure) {
        var debut = LocalDate.now(Dates.MAROC).plusDays(jour).atTime(heure,0);
        return db.inserer("INSERT INTO lessons_availability(teacher_id,start,end,link,withdrawn) VALUES(?,?,?,?,0)",
                prof,Dates.utc(debut),Dates.utc(debut.plusHours(1)),"https://meet.jit.si/CoursAdis-"+UUID.randomUUID());
    }
}
