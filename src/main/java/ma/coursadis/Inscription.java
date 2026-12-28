package ma.coursadis;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Inscription {
    private final Base db;
    private final ProfilPedagogique profils;

    public Inscription(Base db, ProfilPedagogique profils) {
        this.db=db;
        this.profils=profils;
    }

    /** Renvoie zéro si une autre inscription a déjà pris cette adresse. */
    @Transactional
    public int creer(String role,String email,String empreinte) {
        Regle.verifier("teacher".equals(role) || "student".equals(role),"Choisis un rôle valide.");
        // Les colonnes historiques contiennent uniquement le rôle et le numéro public.
        String libelle = Utilisateur.libelleRole(role);
        String sql="""
                INSERT INTO accounts_user(first_name,last_name,role,email,password,date_joined,is_active,is_staff,is_superuser)
                VALUES(?,?,?,?,?,CURRENT_TIMESTAMP,1,0,0)
                """;
        int id;
        if (db.compatibleMySQL()) {
            try { id=db.inserer(sql,libelle,"",role,email,empreinte); }
            catch (DuplicateKeyException doublon) { return 0; }
        } else {
            var ajout=db.liste(sql+" ON CONFLICT DO NOTHING RETURNING id",libelle,"",role,email,empreinte);
            if (ajout.isEmpty()) return 0;
            id=((Number)ajout.getFirst().get("id")).intValue();
        }
        // L’identifiant généré reste unique même si deux inscriptions arrivent ensemble.
        db.modifier("UPDATE accounts_user SET last_name=? WHERE id=?",Integer.toString(id),id);
        if (role.equals("student")) {
            db.modifier("INSERT INTO accounts_student(user_id,level) VALUES(?,'')",id);
            profils.actualiser(id);
        } else db.modifier("INSERT INTO accounts_teacher(user_id,bio) VALUES(?,'')",id);
        return id;
    }
}
