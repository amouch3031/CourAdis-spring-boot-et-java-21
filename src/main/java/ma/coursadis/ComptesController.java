package ma.coursadis;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import static ma.coursadis.Regle.*;

@Controller
public class ComptesController {
    private final Base db;
    private final PasswordEncoder mots;
    private final Inscription inscription;

    private final Google google;

    public ComptesController(Base db, PasswordEncoder mots, Inscription inscription, Google google) {
        this.google=google;
        this.db=db;
        this.mots=mots;
        this.inscription=inscription;
    }

    @ModelAttribute
    public void optionsGoogle(HttpServletRequest req,Model page) {
        if (Set.of("/connexion","/inscription","/profil").contains(req.getRequestURI()))
            google.preparer(req,page);
    }

    @GetMapping("/connexion")
    public String connexion() { return "connexion"; }

    @GetMapping("/inscription")
    public String inscription() { return "inscription"; }

    private String email(String adresse) {
        String normalisee=texte(adresse,254).toLowerCase(Locale.ROOT);
        verifier(normalisee.matches("[^ @]+@[^ @]+[.][^ @]+"), "Adresse e-mail invalide.");
        return normalisee;
    }

    @PostMapping("/inscription")
    @Transactional
    public String creer(String role, String email, String password, String confirmation,
                        Model page, HttpServletResponse reponse) {
        verifier("student".equals(role) || "teacher".equals(role),"Choisis un rôle valide.");
        verifier(password.equals(confirmation),"Les deux mots de passe doivent être identiques.");
        int id=inscription.creer(role,email(email),mots.encode(password));
        if (id==0) {
            reponse.setStatus(HttpServletResponse.SC_CONFLICT);
            page.addAttribute("emailDejaUtilise",true);
            page.addAttribute("role",role);
            page.addAttribute("email",email);
            return "inscription";
        }
        return "redirect:/connexion?cree";
    }

    @GetMapping("/profil")
    public String profil(@ModelAttribute("moi") Utilisateur moi, Model page) {
        page.addAttribute("sansMot",sansMot(moi));
        if (page.containsAttribute("googleClient")) page.addAttribute("googleLie",google.lie(moi.id()));
        if (moi.eleve()) page.addAttribute("profil",db.ligne("""
            SELECT level,category,json_extract(metrics,'$.courses') AS cours,nullif(json_extract(metrics,'$.average'),'null') AS moyenne,
                   (json_extract(metrics,'$.weeks')+0) AS semaines
            FROM accounts_student JOIN learning_studentprofile ON student_id=user_id WHERE student_id=?
            """,moi.id()));
        if (moi.prof()) {
            page.addAttribute("profil",db.ligne("SELECT bio FROM accounts_teacher WHERE user_id=?",moi.id()));
            page.addAttribute("matieres",db.liste("""
                SELECT m.*,t.teacher_id AS choix FROM lessons_subject m LEFT JOIN lessons_teachersubject t
                ON m.id=t.subject_id AND t.teacher_id=? WHERE m.active=1 ORDER BY m.name
                """,moi.id()));
        }
        return "profil";
    }

    @PostMapping("/profil/google")
    public String lierGoogle(@ModelAttribute("moi") Utilisateur moi, HttpServletRequest req, RedirectAttributes flash) {
        try {
            google.associer(req,moi);
            flash.addFlashAttribute("succes","Compte Google associé. Tu peux utiliser les deux modes de connexion.");
        } catch (org.springframework.security.core.AuthenticationException e) {
            throw new Regle("Google n’a pas pu confirmer ce compte. Recharge ton profil puis réessaie.");
        }
        return "redirect:/profil";
    }

    private boolean sansMot(Utilisateur moi) {
        return db.nombre("SELECT count(*) FROM accounts_user JOIN accounts_google ON id=user_id WHERE id=? AND password='!'",moi.id())==1;
    }

    private void verifierMot(Utilisateur moi, String actuel) {
        String hash=(String)db.ligne("SELECT password FROM accounts_user WHERE id=?",moi.id()).get("password");
        verifier(actuel!=null && mots.matches(actuel,hash),"Mot de passe actuel incorrect.");
    }

    @PostMapping("/profil")
    @Transactional
    public String modifier(@ModelAttribute("moi") Utilisateur moi, String actuel,
                           String email, @RequestParam(defaultValue="") String niveau,
                           @RequestParam(defaultValue="") String bio, @RequestParam(required=false) List<Integer> matieres,
                           RedirectAttributes flash) {
        verifierMot(moi,actuel);
        verifier(niveau.length()<=90 && bio.length()<=1200,"Texte trop long.");
        db.modifier("UPDATE accounts_user SET email=? WHERE id=?",email(email),moi.id());
        if (moi.eleve()) db.modifier("UPDATE accounts_student SET level=? WHERE user_id=?",niveau,moi.id());
        if (moi.prof()) {
            db.modifier("UPDATE accounts_teacher SET bio=? WHERE user_id=?",bio,moi.id());
            db.modifier("DELETE FROM lessons_teachersubject WHERE teacher_id=? AND subject_id IN (SELECT id FROM lessons_subject WHERE active=1)",moi.id());
            if (matieres!=null) for (int id : matieres)
                db.modifier("INSERT INTO lessons_teachersubject(teacher_id,subject_id) SELECT ?,id FROM lessons_subject WHERE id=? AND active=1",moi.id(),id);
        }
        flash.addFlashAttribute("succes","Profil enregistré.");
        return "redirect:/profil";
    }

    @PostMapping("/mot-de-passe")
    public String mot(@ModelAttribute("moi") Utilisateur moi, String actuel, String password, String confirmation, HttpSession session) {
        boolean premier=sansMot(moi);
        if (!premier) verifierMot(moi,actuel);
        verifier(password!=null && password.equals(confirmation),"Les mots de passe sont différents.");
        String condition=premier ? " AND password='!'" : "";
        verifier(db.modifier("UPDATE accounts_user SET password=? WHERE id=?"+condition,mots.encode(password),moi.id())==1,
                "Reconnecte-toi avant de modifier ton mot de passe.");
        session.invalidate();
        return "redirect:/connexion?modifie";
    }

    @GetMapping("/notifications")
    public String notifications(@ModelAttribute("moi") Utilisateur moi, Model page) {
        if (moi.prof()) page.addAttribute("demandesEnAttente",db.nombre(
                "SELECT count(*) FROM vue_cours WHERE teacher_id=? AND status='pending'",moi.id())>0);
        page.addAttribute("messages",db.liste("SELECT * FROM accounts_notification WHERE user_id=? ORDER BY created_at DESC,id DESC",moi.id()));
        return "notifications";
    }

    @PostMapping("/notifications")
    public String lire(@ModelAttribute("moi") Utilisateur moi) {
        db.modifier("UPDATE accounts_notification SET `read`=1 WHERE user_id=?",moi.id());
        return "redirect:/notifications";
    }
}
