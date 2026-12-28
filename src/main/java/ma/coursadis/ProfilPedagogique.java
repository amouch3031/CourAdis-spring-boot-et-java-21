package ma.coursadis;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import org.springframework.stereotype.Service;

@Service
public class ProfilPedagogique {
    private final Base db;
    private final ObjectMapper json;

    public ProfilPedagogique(Base db, ObjectMapper json) { this.db=db; this.json=json; }

    public String categorie(int eleve) {
        return (String)db.ligne("SELECT category FROM learning_studentprofile WHERE student_id=?",eleve).get("category");
    }

    public void actualiser(int eleve) {
        var faits=db.liste("""
            SELECT c.start,c.matiere,c.subject_id,b.has_progress,b.needs_support
            FROM vue_cours c LEFT JOIN learning_coursereport b ON b.course_id=c.id
            WHERE c.student_id=? AND c.status='completed' ORDER BY c.start
            """,eleve);
        var moyenne=(Number)db.ligne("""
            SELECT round(avg(score),2) AS moyenne FROM learning_evaluation e
            JOIN lessons_course c ON c.id=e.course_id WHERE c.student_id=? AND c.status='completed'
            """,eleve).get("moyenne");
        int cours=faits.size();
        long semaines=faits.stream().map(x -> Dates.locale((String)x.get("start")).toLocalDate()
                .with(java.time.DayOfWeek.MONDAY)).distinct().count();
        long progres=faits.stream().filter(x -> Integer.valueOf(1).equals(x.get("has_progress"))).count();
        long aide=faits.stream().filter(x -> Integer.valueOf(1).equals(x.get("needs_support"))).count();
        var sujets=faits.stream().map(x -> x.get("matiere")).distinct().toList();
        String categorie;
        if (cours==0) categorie="new";
        else if ((moyenne!=null && moyenne.doubleValue()<10) || aide>progres) categorie="support";
        else if (cours>=3 && semaines>=3 && (sujets.size()>=2 || progres>=2)) categorie="regular";
        else categorie="progress";

        var mesures=new LinkedHashMap<String,Object>();
        mesures.put("courses",cours);
        mesures.put("weeks",semaines);
        mesures.put("average",moyenne);
        mesures.put("subjects",sujets);
        mesures.put("progress",progres);
        mesures.put("difficulties",aide);
        String suite=db.compatibleMySQL()
                ? "ON DUPLICATE KEY UPDATE category=VALUES(category),metrics=VALUES(metrics),updated_at=CURRENT_TIMESTAMP"
                : "ON CONFLICT(student_id) DO UPDATE SET category=excluded.category,metrics=excluded.metrics,updated_at=CURRENT_TIMESTAMP";
        db.modifier("INSERT INTO learning_studentprofile(student_id,category,metrics,updated_at) VALUES(?,?,?,CURRENT_TIMESTAMP) "+suite,
                eleve,categorie,json.valueToTree(mesures).toString());
    }
}
