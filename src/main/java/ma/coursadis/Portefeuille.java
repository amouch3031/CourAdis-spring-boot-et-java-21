package ma.coursadis;

import java.math.BigDecimal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static ma.coursadis.Regle.verifier;

@Service
public class Portefeuille {
    private final Base db;
    public Portefeuille(Base db) { this.db = db; }

    public int solde(int eleve) {
        return db.nombre("SELECT coalesce(sum(delta),0) FROM billing_coursecredit WHERE student_id=?", eleve);
    }

    public int disponible(int eleve) {
        return solde(eleve) - db.nombre("SELECT count(*) FROM lessons_course WHERE student_id=? AND status='pending'", eleve);
    }

    @Transactional
    public void acheter(int eleve, int offre, int quantite, BigDecimal montant, String jeton) {
        var pack = db.ligne("SELECT * FROM billing_offer WHERE id=? AND active=1", offre);
        verifier(quantite == (int) pack.get("quantity")
                && montant.compareTo(new BigDecimal(pack.get("price").toString())) == 0,
                "L’offre a changé. Vérifie le nouveau prix avant de confirmer.");
        int achat = db.inserer("""
                INSERT INTO billing_purchase(student_id,offer_id,quantity,amount,created_at,token)
                VALUES(?,?,?,?,CURRENT_TIMESTAMP,?)
                """, eleve, offre, quantite, montant, jeton);
        db.modifier("""
                INSERT INTO billing_payment(purchase_id,provider,reference,paid_at)
                VALUES(?,'Simulation',?,CURRENT_TIMESTAMP)
                """, achat, "SIM-" + jeton);
        db.modifier("""
                INSERT INTO billing_coursecredit(student_id,purchase_id,delta,created_at)
                VALUES(?,?,?,CURRENT_TIMESTAMP)
                """, eleve, achat, quantite);
    }
}
