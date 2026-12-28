package ma.coursadis;

import java.time.*;
import java.util.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class CoursController {
    private final Base db;
    private final Planning planning;
    public CoursController(Base db, Planning planning) { this.db=db; this.planning=planning; }

    @GetMapping("/recherche")
    public String rechercher(@RequestParam(defaultValue="0") int matiere, @RequestParam(defaultValue="") String nom,
                             @RequestParam(required=false) LocalDate jour, Model page) {
        page.addAttribute("matieres",db.liste("SELECT * FROM lessons_subject WHERE active ORDER BY name"));
        String debut=jour==null ? Dates.maintenant() : Dates.utc(jour.atStartOfDay());
        String fin=jour==null ? "9999-12-31 23:59:59" : Dates.utc(jour.plusDays(1).atStartOfDay());
        page.addAttribute("profs",db.liste("""
            SELECT u.id,concat(u.first_name,' ',u.last_name) AS nom,t.bio,replace(group_concat(m.name), ',', ' · ') AS matieres,
                (SELECT min(start) FROM libres WHERE teacher_id=u.id AND start>=? AND start<?) AS prochain
            FROM accounts_teacher t JOIN accounts_user u ON u.id=t.user_id
            JOIN lessons_teachersubject ts ON ts.teacher_id=u.id JOIN lessons_subject m ON ts.subject_id=m.id
            WHERE u.is_active=1 AND m.active=1 AND instr(lower(concat(u.first_name,' ',u.last_name)),lower(?))>0
              AND (?=0 OR u.id IN (SELECT teacher_id FROM lessons_teachersubject WHERE subject_id=?))
            GROUP BY u.id,u.first_name,u.last_name,t.bio HAVING prochain IS NOT NULL ORDER BY prochain
            """,debut,fin,nom.strip(),matiere,matiere));
        page.addAttribute("choix",matiere);
        page.addAttribute("jour",jour);
        page.addAttribute("nom",nom);
        return "recherche";
    }

    @GetMapping("/professeurs/{id}")
    public String professeur(@PathVariable int id,@RequestParam(defaultValue="0") int matiere,
                             @RequestParam(required=false) LocalDate jour,Model page) {
        page.addAttribute("prof",db.ligne("""
                SELECT concat(first_name,' ',last_name) AS nom,bio FROM accounts_teacher JOIN accounts_user
                ON id=user_id WHERE id=? AND is_active=1
                """,id));
        page.addAttribute("matieres",db.liste("""
                SELECT m.* FROM lessons_subject m JOIN lessons_teachersubject t ON m.id=t.subject_id
                WHERE m.active=1 AND t.teacher_id=? ORDER BY m.name
                """,id));
        page.addAttribute("choix",matiere);
        page.addAttribute("plages",db.liste("SELECT * FROM libres WHERE teacher_id=? ORDER BY start",id)
                .stream().filter(a -> jour==null || Dates.locale((String)a.get("start")).toLocalDate().equals(jour)).toList());
        return "professeur";
    }

    @PostMapping("/reservation")
    public String reserver(@ModelAttribute("moi") Utilisateur moi, int plage, int matiere, RedirectAttributes flash) {
        int id=planning.reserver(moi.id(),plage,matiere);
        flash.addFlashAttribute("succes","Demande envoyée. Un crédit est réservé jusqu’à la réponse du professeur.");
        return "redirect:/cours/"+id;
    }

    @GetMapping("/cours/{id}")
    public String detail(@ModelAttribute("moi") Utilisateur moi, @PathVariable int id, Model page) {
        var c=planning.cours(moi,id);
        page.addAttribute("c",c);
        page.addAttribute("b",db.ligne("SELECT * FROM lessons_booking WHERE course_id=?",id));
        if (!moi.admin() && c.get("status").equals("confirmed")) {
            String lien=(String)db.ligne("SELECT link FROM lessons_availability WHERE id=?",c.get("slot_id")).get("link");
            if (Planning.lienValide(lien)) page.addAttribute("video",lien);
        }
        if (!moi.admin() && c.get("status").equals("completed")) {
            page.addAttribute("bilan",db.liste("SELECT * FROM learning_coursereport WHERE course_id=?",id).stream().findFirst().orElse(Map.of()));
        }
        if (!moi.admin() && Set.of("confirmed","completed").contains(c.get("status"))) {
            page.addAttribute("documents",db.liste("""
                    SELECT * FROM ressources WHERE course_id=? AND (?='completed' OR kind='coursepdf')
                    ORDER BY created_at DESC,id DESC
                    """,id,c.get("status")));
        }
        return "detail";
    }

    @PostMapping("/cours/{id}")
    public String changer(@ModelAttribute("moi") Utilisateur moi,@PathVariable int id,String action) {
        planning.changer(moi,id,action);
        return "redirect:/cours/"+id;
    }

    @GetMapping("/disponibilites")
    public String disponibilites(@ModelAttribute("moi") Utilisateur moi,Model page) {
        page.addAttribute("sansMatiere",db.nombre("""
                SELECT count(*) FROM lessons_teachersubject t
                JOIN lessons_subject m ON m.id=t.subject_id
                WHERE t.teacher_id=? AND m.active=1
                """,moi.id())==0);
        page.addAttribute("plages",db.liste("SELECT * FROM libres WHERE teacher_id=? ORDER BY start",moi.id()));
        return "disponibilites";
    }

    @PostMapping("/disponibilites")
    public String ajouter(@ModelAttribute("moi") Utilisateur moi, LocalDateTime debut, LocalDateTime fin, String lien) {
        planning.publier(moi.id(),debut,fin,lien);
        return "redirect:/disponibilites";
    }

    @PostMapping("/disponibilites/{id}")
    public String retirer(@ModelAttribute("moi") Utilisateur moi,@PathVariable int id) {
        planning.retirer(moi.id(),id);
        return "redirect:/disponibilites";
    }

    @GetMapping("/eleves")
    public String eleves(@ModelAttribute("moi") Utilisateur moi, Model page) {
        page.addAttribute("eleves",db.liste("""
            SELECT student_id,eleve,level,count(*) AS cours,group_concat(DISTINCT matiere) AS matieres
            FROM vue_cours JOIN accounts_student ON student_id=user_id
            WHERE teacher_id=? AND status!='cancelled' GROUP BY student_id,eleve,level
            """,moi.id()));
        return "eleves";
    }
}
