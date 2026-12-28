package ma.coursadis;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import java.time.LocalDateTime;
import java.net.URI;
import java.util.Map;
import static ma.coursadis.Regle.verifier;

@Service
public class Planning {
    private final Base db;
    private final Portefeuille credits;
    private final ProfilPedagogique profils;

    public Planning(Base db, Portefeuille credits, ProfilPedagogique profils) {
        this.db = db;
        this.credits = credits;
        this.profils = profils;
    }

    public Map<String,Object> cours(Utilisateur moi, int id) {
        var c = db.ligne("SELECT * FROM vue_cours WHERE id=?", id);
        if (!moi.admin() && !c.get("teacher_id").equals(moi.id()) && !c.get("student_id").equals(moi.id()))
            throw new AccessDeniedException("Cours privé");
        return c;
    }

    public static boolean lienValide(String lien) {
        try {
            var uri = URI.create(lien);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost()!=null && uri.getUserInfo()==null;
        } catch (IllegalArgumentException e) { return false; }
    }

    @Transactional
    public void publier(int prof, LocalDateTime debut, LocalDateTime fin, String lien) {
        String start = Dates.utc(debut);
        String end = Dates.utc(fin);
        verifier(start.compareTo(Dates.maintenant()) > 0 && end.compareTo(start) > 0, "Choisis une plage future de durée positive.");
        verifier(lienValide(lien) && lien.length() <= 500, "Indique le lien HTTPS de ta salle vidéo.");
        verifier(db.nombre("""
                SELECT count(*) FROM lessons_availability WHERE teacher_id=? AND withdrawn=0 AND start<? AND end>?
                """, prof, end, start) == 0, "Cette plage chevauche un autre créneau.");
        db.modifier("INSERT INTO lessons_availability(teacher_id,start,end,link,withdrawn) VALUES(?,?,?,?,0)",
                prof, start, end, lien);
    }

    @Transactional
    public void retirer(int prof, int id) {
        verifier(db.modifier("""
                UPDATE lessons_availability SET withdrawn=1 WHERE teacher_id=? AND id=? AND id IN (SELECT id FROM libres)
                """, prof, id) == 1, "Ce créneau ne peut plus être retiré.");
    }

    @Transactional
    public int reserver(int eleve, int plage, int matiere) {
        var libre = db.ligne("""
                SELECT l.* FROM libres l JOIN lessons_teachersubject t ON t.teacher_id=l.teacher_id
                JOIN lessons_subject m ON m.id=t.subject_id WHERE l.id=? AND m.id=? AND m.active=1
                """, plage, matiere);
        verifier(db.nombre("""
                SELECT count(*) FROM vue_cours WHERE student_id=? AND status IN ('pending','confirmed') AND start<? AND end>?
                """, eleve, libre.get("end"), libre.get("start")) == 0, "Tu as déjà un cours à cette heure.");
        verifier(credits.disponible(eleve)>0, "Il te faut un crédit disponible pour réserver.");
        int id = db.inserer("INSERT INTO lessons_course(status,slot_id,student_id,subject_id) VALUES('pending',?,?,?)",
                plage, eleve, matiere);
        db.modifier("INSERT INTO lessons_booking(course_id,requested_at) VALUES(?,CURRENT_TIMESTAMP)", id);
        notifier(id, "Demande en attente de confirmation.");
        return id;
    }

    @Transactional
    public void changer(Utilisateur moi, int id, String action) {
        var c = cours(moi, id);
        int eleve = (int)c.get("student_id");
        boolean attente = c.get("status").equals("pending");
        verifier((attente || c.get("status").equals("confirmed"))
                && ((String)c.get("start")).compareTo(Dates.maintenant())>0, "Ce cours n’est plus modifiable.");
        if ("confirmer".equals(action)) {
            if (!moi.prof()) throw new AccessDeniedException("Professeur requis");
            verifier(attente && credits.solde(eleve)>0 && db.nombre("SELECT is_active FROM accounts_user WHERE id=?", eleve)==1,
                    "La confirmation est impossible.");
            mouvement(eleve, id, -1);
            db.modifier("UPDATE lessons_booking SET confirmed_at=CURRENT_TIMESTAMP WHERE course_id=?",id);
            db.modifier("UPDATE lessons_course SET status='confirmed' WHERE id=?",id);
            notifier(id, "Cours confirmé.");
        } else {
            verifier("annuler".equals(action), "Action inconnue.");
            if (!attente) mouvement(eleve, id, 1);
            annuler(id, attente ? "Demande annulée sans débit." : "Cours annulé et crédit remboursé.");
        }
    }

    private void mouvement(int eleve, int id, int delta) {
        db.modifier("INSERT INTO billing_coursecredit(student_id,course_id,delta,created_at) VALUES(?,?,?,CURRENT_TIMESTAMP)",
                eleve, id, delta);
    }

    private void annuler(int id, String message) {
        db.modifier("UPDATE lessons_course SET status='cancelled' WHERE id=?", id);
        db.modifier("UPDATE lessons_booking SET cancelled_at=CURRENT_TIMESTAMP WHERE course_id=?", id);
        notifier(id, message);
    }

    private void notifier(int id, String texte) {
        var c = db.ligne("SELECT * FROM vue_cours WHERE id=?",id);
        String message = c.get("matiere") + " · " + new Dates().format((String)c.get("start"),"dd/MM à HH:mm") + " · " + texte;
        db.modifier("""
            INSERT INTO accounts_notification(user_id,text,created_at,`read`)
            VALUES(?,?,CURRENT_TIMESTAMP,0),(?,?,CURRENT_TIMESTAMP,0)
            """, c.get("student_id"), message, c.get("teacher_id"), message);
    }

    @Transactional
    public void synchroniser() {
        for (var c : db.liste("""
                SELECT id,status,student_id FROM vue_cours WHERE (status='pending' AND start<=CURRENT_TIMESTAMP)
                OR (status='confirmed' AND end<=CURRENT_TIMESTAMP)
                """)) {
            int id = (int)c.get("id");
            if (c.get("status").equals("pending")) annuler(id, "Demande expirée sans débit.");
            else {
                db.modifier("UPDATE lessons_course SET status='completed' WHERE id=?", id);
                profils.actualiser((int)c.get("student_id"));
                notifier(id, "Cours terminé.");
            }
        }
    }
}
