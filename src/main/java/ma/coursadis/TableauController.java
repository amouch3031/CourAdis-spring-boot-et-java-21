package ma.coursadis;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
public class TableauController {
    private final Base db;
    private final Portefeuille credits;
    public TableauController(Base db, Portefeuille credits) { this.db=db; this.credits=credits; }

    private List<Map<String,Object>> planning(Utilisateur moi) {
        return db.liste("""
            SELECT * FROM vue_cours WHERE (?='admin' OR student_id=? OR teacher_id=?) ORDER BY start
            """,moi.role(),moi.id(),moi.id());
    }

    public record CaseJour(LocalDate date, boolean actif, boolean cours, boolean aujourdHui) {}

    @GetMapping("/")
    public String accueil(@ModelAttribute("moi") Utilisateur moi, @RequestParam(required=false) YearMonth mois, Model page) {
        var tous=planning(moi);
        var actifs=tous.stream().filter(c -> Set.of("pending","confirmed").contains(c.get("status"))).toList();
        page.addAttribute("cours",actifs.stream().limit(4).toList());
        page.addAttribute("prochain",actifs.stream().filter(c -> c.get("status").equals("confirmed")).findFirst().orElse(null));
        page.addAttribute("attente",actifs.stream().filter(c -> c.get("status").equals("pending")).count());
        page.addAttribute("termines",tous.stream().filter(c -> c.get("status").equals("completed")).count());
        if (moi.eleve()) page.addAttribute("disponible",credits.disponible(moi.id()));
        if (moi.prof()) {
            page.addAttribute("libres",db.nombre("SELECT count(*) FROM libres WHERE teacher_id=?",moi.id()));
            page.addAttribute("eleves",db.nombre("SELECT count(DISTINCT student_id) FROM vue_cours WHERE teacher_id=? AND status!='cancelled'",moi.id()));
            page.addAttribute("bilans",db.nombre("SELECT count(*) FROM vue_cours WHERE teacher_id=? AND status='completed' AND id NOT IN (SELECT course_id FROM learning_coursereport)",moi.id()));
        }
        if (moi.admin()) page.addAttribute("stats",db.ligne("""
            SELECT (SELECT count(*) FROM accounts_student) AS eleves,(SELECT count(*) FROM accounts_teacher) AS profs,
            (SELECT coalesce(sum(amount),0) FROM billing_purchase) AS ventes,(SELECT count(*) FROM accounts_user WHERE is_active=0) AS suspendus
            """));
        LocalDate today=LocalDate.now(Dates.MAROC);
        if (mois==null) mois=YearMonth.from(today);
        Set<LocalDate> dates=new HashSet<>();
        for (var c:tous) if (!c.get("status").equals("cancelled"))
            dates.add(Dates.locale((String)c.get("start")).toLocalDate());
        var jours=new ArrayList<CaseJour>();
        LocalDate debut=mois.atDay(1).with(DayOfWeek.MONDAY);
        LocalDate fin=mois.atEndOfMonth().with(DayOfWeek.SUNDAY);
        for (LocalDate d=debut; !d.isAfter(fin); d=d.plusDays(1))
            jours.add(new CaseJour(d,mois.equals(YearMonth.from(d)),dates.contains(d),d.equals(today)));
        page.addAttribute("jours",jours);
        page.addAttribute("mois",mois.format(DateTimeFormatter.ofPattern("MMMM uuuu",Locale.FRENCH)));
        page.addAttribute("avant",mois.minusMonths(1));
        page.addAttribute("apres",mois.plusMonths(1));
        return "accueil";
    }

    @GetMapping("/cours")
    public String liste(@ModelAttribute("moi") Utilisateur moi, @RequestParam(defaultValue="next") String filtre,
                        @RequestParam(required=false) LocalDate jour, Model page) {
        var liste=planning(moi).stream().filter(c -> {
            String etat=(String)c.get("status");
            if (jour!=null) return !etat.equals("cancelled") && Dates.locale((String)c.get("start")).toLocalDate().equals(jour);
            return filtre.equals("next") ? etat.equals("pending") || etat.equals("confirmed") : etat.equals(filtre);
        }).toList();
        page.addAttribute("cours",Set.of("completed","cancelled").contains(filtre) ? liste.reversed() : liste);
        page.addAttribute("filtre",jour==null ? filtre : "");
        page.addAttribute("jour",jour);
        return "cours";
    }
}
