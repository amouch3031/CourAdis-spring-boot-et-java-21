package ma.coursadis;

import java.io.IOException;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import static ma.coursadis.Regle.*;

@Controller
public class SuiviController {
    private final Base db;
    private final Planning planning;
    private final ProfilPedagogique profils;

    public SuiviController(Base db, Planning planning, ProfilPedagogique profils) {
        this.db=db;
        this.planning=planning;
        this.profils=profils;
    }

    @GetMapping("/ressources")
    public String ressources(@ModelAttribute("moi") Utilisateur moi, @RequestParam(defaultValue="") String type,
                             @RequestParam(defaultValue="0") int eleve, Model page) {
        page.addAttribute("type",type);
        if (moi.prof()) {
            page.addAttribute("seancesAVenir",db.liste("""
                SELECT * FROM vue_cours
                WHERE teacher_id=? AND (?=0 OR student_id=?)
                  AND status IN ('pending','confirmed') AND end>?
                ORDER BY CASE WHEN status='pending' THEN 0 ELSE 1 END, start, id
                """,moi.id(),eleve,eleve,Dates.maintenant()));
        }
        page.addAttribute("cours",db.liste("""
            SELECT c.*,b.updated_at AS publication FROM vue_cours c
            LEFT JOIN learning_coursereport b ON b.course_id=c.id
            WHERE status='completed' AND (student_id=? OR teacher_id=?)
            AND (?=0 OR student_id=?) ORDER BY start DESC
            """,moi.id(),moi.id(),eleve,eleve));
        page.addAttribute("documents",db.liste("""
            SELECT r.*,c.matiere,c.eleve FROM ressources r JOIN vue_cours c ON r.course_id=c.id
            WHERE (c.status='completed' OR (c.status='confirmed' AND r.kind='coursepdf'))
            AND (student_id=? OR teacher_id=?) AND (?='' OR r.kind=?)
            AND (?=0 OR student_id=?) ORDER BY r.created_at DESC,r.id DESC
            """,moi.id(),moi.id(),type,type,eleve,eleve));
        page.addAttribute("eleve",eleve);
        return "ressources";
    }

    private int auteur(Utilisateur moi,int id) {
        var c=planning.cours(moi,id);
        if (!moi.prof() || !c.get("status").equals("completed")) throw new AccessDeniedException("Cours terminé requis");
        return (int)c.get("student_id");
    }

    private void notifier(int eleve,String message) {
        profils.actualiser(eleve);
        db.modifier("INSERT INTO accounts_notification(user_id,created_at,`read`,text) VALUES(?,CURRENT_TIMESTAMP,0,?)",eleve,message);
    }

    @PostMapping("/suivi/{id}/bilan")
    @Transactional
    public String bilan(@ModelAttribute("moi") Utilisateur moi, @PathVariable int id, String exercices,
                        String progres, String difficultes, String commentaire, RedirectAttributes flash,
                        @RequestParam(defaultValue="false") boolean avance, @RequestParam(defaultValue="false") boolean aide) {
        int eleve=auteur(moi,id);
        verifier(progres!=null && difficultes!=null && commentaire!=null &&
                progres.length()<=4000 && difficultes.length()<=4000 && commentaire.length()<=4000,
                "Chaque rubrique du compte rendu est limitée à 4 000 caractères.");
        String suite=db.compatibleMySQL() ? """
            ON DUPLICATE KEY UPDATE exercises=VALUES(exercises),progress=VALUES(progress),
            difficulties=VALUES(difficulties),comments=VALUES(comments),has_progress=VALUES(has_progress),
            needs_support=VALUES(needs_support),updated_at=CURRENT_TIMESTAMP
            """ : """
            ON CONFLICT(course_id) DO UPDATE SET exercises=excluded.exercises,progress=excluded.progress,
            difficulties=excluded.difficulties,comments=excluded.comments,has_progress=excluded.has_progress,
            needs_support=excluded.needs_support,updated_at=CURRENT_TIMESTAMP
            """;
        db.modifier("""
            INSERT INTO learning_coursereport(course_id,exercises,progress,difficulties,comments,has_progress,needs_support,updated_at)
            VALUES(?,?,?,?,?,?,?,CURRENT_TIMESTAMP)
            """+suite,id,texte(exercices,4000),progres,difficultes,commentaire,avance,aide);
        notifier(eleve,"Le compte rendu de ta séance est disponible dans Ressources.");
        flash.addFlashAttribute("succes","Compte rendu enregistré et partagé avec l’élève.");
        return "redirect:/cours/"+id;
    }

    private int enregistrer(MultipartFile fichier) throws IOException {
        byte[] contenu=fichier.getBytes();
        String nom=Objects.toString(fichier.getOriginalFilename(),"").replaceAll("[^a-zA-Z0-9._-]","_");
        verifier(nom.length()<=150 && !nom.isEmpty(),"Nom de fichier invalide.");
        String extension=nom.toLowerCase(Locale.ROOT);
        if (extension.endsWith(".pdf")) {
            String pdf=new String(contenu,StandardCharsets.ISO_8859_1);
            verifier(pdf.startsWith("%PDF-") && pdf.contains("startxref") &&
                    pdf.lastIndexOf("%%EOF")>=Math.max(0,pdf.length()-1024),"PDF invalide.");
        } else {
            verifier(extension.endsWith(".txt"),"Choisis un fichier PDF ou TXT.");
            try {
                String texte=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(contenu)).toString();
                verifier(texte.indexOf(0)<0,"Fichier texte invalide.");
            } catch (CharacterCodingException e) { throw new Regle("Le texte doit être en UTF-8."); }
        }
        return Documents.ajouter(db,null,nom,contenu);
    }

    @Transactional(rollbackFor=IOException.class)
    @PostMapping("/suivi/{id}/depot")
    public String depot(@ModelAttribute("moi") Utilisateur moi,@PathVariable int id, String type, String titre,
                        @RequestParam(defaultValue="") String description, RedirectAttributes flash,
                        @RequestParam(required=false) Double note,
                        @RequestParam(required=false) MultipartFile fichier) throws IOException {
        boolean support="coursepdf".equals(type);
        int eleve;
        if (support) {
            var cours=planning.cours(moi,id);
            if (!moi.prof() || !Set.of("confirmed","completed").contains(cours.get("status")))
                throw new AccessDeniedException("Séance confirmée ou terminée requise");
            eleve=(int)cours.get("student_id");
            verifier(fichier!=null && !fichier.isEmpty() &&
                    Objects.toString(fichier.getOriginalFilename(),"").toLowerCase(Locale.ROOT).endsWith(".pdf"),
                    "Joins un cours au format PDF.");
        } else eleve=auteur(moi,id);
        boolean evaluation="evaluation".equals(type);
        verifier(support || Set.of("exercise","practicalsheet","evaluation").contains(type),"Type inconnu.");
        verifier(description.length()<=4000,"Description limitée à 4 000 caractères.");
        verifier(!evaluation || (note!=null && note>=0 && note<=20),"La note doit être comprise entre 0 et 20.");
        Integer document=fichier==null || fichier.isEmpty() ? null : enregistrer(fichier);
        verifier(evaluation || document!=null,"Joins un fichier à cette ressource.");
        titre=texte(titre,140);
        if (evaluation) {
            db.modifier("""
                INSERT INTO learning_evaluation(course_id,title,description,document_id,score,created_at)
                VALUES(?,?,?,?,?,CURRENT_TIMESTAMP)
                """,id,titre,description,document,note);
        } else {
            String table=support ? "learning_coursepdf" : type.equals("exercise") ? "learning_exercise" : "learning_practicalsheet";
            db.modifier("INSERT INTO "+table+"(course_id,title,description,document_id,created_at) VALUES(?,?,?,?,CURRENT_TIMESTAMP)",
                    id,titre,description,document);
        }
        notifier(eleve,(support ? "Cours PDF disponible · " : "Nouvelle publication · ")+titre);
        flash.addFlashAttribute("succes",support ? "Cours PDF partagé avec l’élève." : "Ressource publiée.");
        return "redirect:/cours/"+id;
    }

    @GetMapping("/fichiers/{id}")
    public ResponseEntity<byte[]> fichier(@ModelAttribute("moi") Utilisateur moi,@PathVariable int id) {
        var docs=db.liste("""
            SELECT d.* FROM learning_document d JOIN ressources r ON r.document_id=d.id
            JOIN vue_cours c ON c.id=r.course_id WHERE d.id=?
            AND (c.status='completed' OR (c.status='confirmed' AND r.kind='coursepdf'))
            AND (c.student_id=? OR c.teacher_id=?)
            """,id,moi.id(),moi.id());
        if (docs.isEmpty()) throw new AccessDeniedException("Document privé");
        var doc=docs.getFirst();
        var nom=ContentDisposition.attachment().filename((String)doc.get("name"), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,nom.toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM).body(Documents.lire(db,id,(byte[])doc.get("content")));
    }
}
