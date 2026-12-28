package ma.coursadis;

import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.math.BigDecimal;
import java.text.Normalizer;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import static ma.coursadis.Regle.*;

@Controller
public class GestionController {
    private final Base db;
    private final Portefeuille portefeuille;
    private final ProfilPedagogique profils;
    private final SessionRegistry sessions;

    public GestionController(Base db, Portefeuille portefeuille, ProfilPedagogique profils, SessionRegistry sessions) {
        this.sessions=sessions;
        this.db=db;
        this.portefeuille=portefeuille;
        this.profils=profils;
    }

    @GetMapping("/credits")
    public String credits(@ModelAttribute("moi") Utilisateur moi, HttpSession session, Model page) {
        var jeton=UUID.randomUUID().toString();
        session.setAttribute("achat",jeton);
        page.addAttribute("jeton",jeton);
        page.addAttribute("categorie",profils.categorie(moi.id()));
        page.addAttribute("offres",db.liste("SELECT * FROM billing_offer WHERE active ORDER BY price"));
        page.addAttribute("solde",portefeuille.solde(moi.id()));
        page.addAttribute("disponible",portefeuille.disponible(moi.id()));
        page.addAttribute("journal",db.liste("""
            SELECT j.*, m.matiere, o.name AS offre, p.amount FROM billing_coursecredit j
            LEFT JOIN billing_purchase p ON p.id=j.purchase_id LEFT JOIN billing_offer o ON o.id=p.offer_id
            LEFT JOIN vue_cours m ON m.id=j.course_id WHERE j.student_id=? ORDER BY j.created_at DESC,j.id DESC
            """,moi.id()));
        return "credits";
    }

    @PostMapping("/credits")
    public String achat(@ModelAttribute("moi") Utilisateur moi, HttpSession session, String jeton,
                        int offre, int quantite, BigDecimal prix, RedirectAttributes flash) {
        verifier(jeton!=null && jeton.equals(session.getAttribute("achat")),"Actualise la page avant un nouvel achat.");
        session.removeAttribute("achat");
        portefeuille.acheter(moi.id(),offre,quantite,prix,jeton);
        flash.addFlashAttribute("succes","Achat simulé enregistré. Ton solde a été mis à jour.");
        return "redirect:/credits";
    }

    @GetMapping("/admin/utilisateurs")
    public String utilisateurs(@RequestParam(defaultValue="") String q, @RequestParam(defaultValue="") String role,
                               @RequestParam(defaultValue="") String statut, Model page) {
        String recherche=q.strip();
        String filtre=normaliser(recherche);
        var comptes=db.liste("""
            SELECT id,first_name,last_name,email,role,is_active FROM accounts_user
            WHERE (?='' OR role=?) AND (?='' OR is_active=?)
            ORDER BY id DESC
            """,role,role,statut,filtreStatut(statut));
        page.addAttribute("comptes",comptes.stream().filter(u -> filtre.isEmpty() ||
                normaliser(u.get("first_name")+" "+u.get("last_name")).contains(filtre) ||
                normaliser((String)u.get("email")).contains(filtre)).toList());
        page.addAttribute("q",recherche);
        page.addAttribute("role",role);
        page.addAttribute("statut",statut);
        return "utilisateurs";
    }

    // Même recherche avec ou sans accents, sous MariaDB comme sous SQLite.
    private String normaliser(String valeur) {
        return Normalizer.normalize(valeur,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
    }

    private int filtreStatut(String statut) {
        return switch (statut) {
            case "", "actif" -> 1;
            case "suspendu" -> 0;
            default -> throw new Regle("Statut inconnu.");
        };
    }

    @PostMapping("/admin/utilisateurs/{id}")
    public String suspendre(@ModelAttribute("moi") Utilisateur moi, @PathVariable int id,
                            @RequestParam boolean actif, @RequestParam(defaultValue="") String q,
                            @RequestParam(defaultValue="") String role, @RequestParam(defaultValue="") String statut,
                            RedirectAttributes flash) {
        verifier(moi.admin() && moi.id()!=id,"Vous ne pouvez pas modifier votre propre accès.");
        // Une seule écriture en autocommit. Un deuxième clic conserve le statut demandé.
        verifier(db.modifier("UPDATE accounts_user SET is_active=? WHERE id=?",actif?1:0,id)==1,
                "Ce compte est introuvable.");
        if (!actif) {
            for (Object principal : sessions.getAllPrincipals()) {
                if (principal instanceof UserDetails u && u.getUsername().equals(Integer.toString(id))) {
                    sessions.getAllSessions(u,false).forEach(session -> session.expireNow());
                }
            }
        }
        if (!q.isBlank()) flash.addAttribute("q",q);
        if (!role.isBlank()) flash.addAttribute("role",role);
        if (!statut.isBlank()) flash.addAttribute("statut",statut);
        flash.addFlashAttribute("compteModifie",id);
        flash.addFlashAttribute("succes",actif ? "Compte réactivé." : "Compte suspendu.");
        return "redirect:/admin/utilisateurs";
    }

    @GetMapping("/admin/matieres")
    public String matieres(Model page) {
        page.addAttribute("offre",false);
        page.addAttribute("items",db.liste("SELECT * FROM lessons_subject ORDER BY name"));
        return "catalogue";
    }

    @GetMapping("/admin/offres")
    public String offres(Model page) {
        page.addAttribute("offre",true);
        page.addAttribute("items",db.liste("SELECT * FROM billing_offer ORDER BY price"));
        return "catalogue";
    }

    @PostMapping("/admin/matieres")
    public String matiere(@RequestParam(defaultValue="0") int id,String nom,@RequestParam(defaultValue="false") boolean actif) {
        nom=texte(nom,80);
        if (id==0) db.modifier("INSERT INTO lessons_subject(name,active) VALUES(?,?)",nom,actif);
        else db.modifier("UPDATE lessons_subject SET name=?,active=? WHERE id=?",nom,actif,id);
        return "redirect:/admin/matieres";
    }

    @PostMapping("/admin/offres")
    public String offre(@RequestParam(defaultValue="0") int id,String nom,int quantite, BigDecimal prix,
                        String cible,@RequestParam(defaultValue="false") boolean actif) {
        nom=texte(nom,80);
        verifier(Set.of("","new","regular","progress","support").contains(cible)
                && quantite>0 && quantite<=1000 && prix.signum()>0 && prix.scale()<=2 && prix.precision()<=10,"Offre invalide.");
        if (id==0) db.modifier("INSERT INTO billing_offer(name,quantity,price,target,active) VALUES(?,?,?,?,?)",nom,quantite,prix,cible,actif);
        else db.modifier("UPDATE billing_offer SET name=?,quantity=?,price=?,target=?,active=? WHERE id=?",nom,quantite,prix,cible,actif,id);
        return "redirect:/admin/offres";
    }
}
