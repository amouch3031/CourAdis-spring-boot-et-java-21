package ma.coursadis;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"coursadis.source=aucun","spring.sql.init.mode=always",
        "coursadis.google-client-id=test.apps.googleusercontent.com",
        "spring.datasource.hikari.connection-init-sql=SELECT 1", "spring.datasource.url=jdbc:sqlite::memory:?foreign_keys=on"})
@AutoConfigureMockMvc
@Transactional
class GestionComptesTest {
    @MockitoBean JwtDecoder decodeur;
    @Autowired Base db;
    @Autowired MockMvc web;
    @Autowired PasswordEncoder encodeur;

    private static final String MOT = "ExempleLocal123";
    private static final String SUSPENSION = "Votre compte a été suspendu. Veuillez contacter l'administration.";

    private void statut(int id, boolean actif) throws Exception {
        web.perform(post("/admin/utilisateurs/"+id).with(user("1").roles("admin")).with(csrf())
                    .param("actif",Boolean.toString(actif)))
                .andExpect(redirectedUrl("/admin/utilisateurs"));
        assertEquals(actif?1:0,db.nombre("SELECT is_active FROM accounts_user WHERE id=?",id));
    }

    private MockHttpSession connecter(String email) throws Exception {
        return (MockHttpSession) web.perform(post("/connexion").with(csrf()).param("email",email).param("password",MOT))
                .andExpect(redirectedUrl("/")).andReturn().getRequest().getSession(false);
    }

    @Test void suspensionAvecReservationsGardeLesDonnees() throws Exception {
        var cours=db.liste("SELECT * FROM lessons_course ORDER BY id");
        var reservations=db.liste("SELECT * FROM lessons_booking ORDER BY course_id");
        var credits=db.liste("SELECT * FROM billing_coursecredit ORDER BY id");
        var ressources=db.liste("SELECT * FROM ressources");
        assertTrue(db.nombre("SELECT count(*) FROM lessons_course WHERE student_id=2 AND status='pending'")>0);
        statut(2,false);
        statut(3,false);
        statut(2,false); // Un double envoi ne doit jamais réactiver un compte.
        statut(2,true);
        statut(3,true);
        assertEquals(cours,db.liste("SELECT * FROM lessons_course ORDER BY id"));
        assertEquals(reservations,db.liste("SELECT * FROM lessons_booking ORDER BY course_id"));
        assertEquals(credits,db.liste("SELECT * FROM billing_coursecredit ORDER BY id"));
        assertEquals(ressources,db.liste("SELECT * FROM ressources"));
    }

    @Test void suspensionPuisReactivationSansRequeteIntermediaire() throws Exception {
        web.perform(post("/inscription").with(csrf()).param("email","session@example.test")
                .param("password",MOT).param("confirmation",MOT).param("role","student")).andExpect(redirectedUrl("/connexion?cree"));
        int id=db.nombre("SELECT id FROM accounts_user WHERE email='session@example.test'");
        var session=connecter("session@example.test");
        web.perform(get("/credits").session(session)).andExpect(status().isOk());
        statut(id,false);
        statut(id,true);
        web.perform(get("/credits").session(session)).andExpect(status().is3xxRedirection());
        assertTrue(session.isInvalid());
        web.perform(get("/credits").session(connecter("session@example.test"))).andExpect(status().isOk());
    }

    @Test void connexionRefuseeApresSuspension() throws Exception {
        db.modifier("UPDATE accounts_user SET password=?,is_active=0 WHERE id=2",encodeur.encode(MOT));
        web.perform(post("/connexion").with(csrf()).param("email","eleve@coursadis.test").param("password",MOT))
                .andExpect(redirectedUrl("/connexion?suspendu"));
        web.perform(get("/connexion?suspendu")).andExpect(status().isOk())
                .andExpect(content().string(containsString(SUSPENSION)));
    }

    private int inscrire(String role,String adresse) throws Exception {
        web.perform(post("/inscription").with(csrf()).param("email",adresse)
                .param("password",MOT).param("confirmation",MOT).param("role",role))
                .andExpect(redirectedUrl("/connexion?cree"));
        return db.nombre("""
                SELECT id FROM accounts_user WHERE email=? AND role=? AND is_active=1
                    AND is_staff=0 AND is_superuser=0
                """,adresse,role);
    }

    @Test void inscriptionEleveEtAccesAuxCredits() throws Exception {
        int id=inscrire("student","inscription-eleve@example.test");
        assertEquals(1,db.nombre("SELECT count(*) FROM accounts_student WHERE user_id=?",id));
        web.perform(get("/credits").session(connecter("inscription-eleve@example.test"))).andExpect(status().isOk());
    }

    @Test void inscriptionProfesseurEtAccesApresReactivation() throws Exception {
        String email="inscription-prof@example.test";
        int id=inscrire("teacher",email);
        assertEquals(1,db.nombre("SELECT count(*) FROM accounts_teacher WHERE user_id=?",id));
        var session=connecter(email);
        web.perform(get("/disponibilites").session(session)).andExpect(status().isOk());
        statut(id,false);
        web.perform(get("/disponibilites").session(session)).andExpect(redirectedUrl("/connexion?suspendu"));
        assertTrue(session.isInvalid());
        statut(id,true);
        var seconde=connecter(email);
        web.perform(get("/disponibilites").session(seconde)).andExpect(status().isOk());
        web.perform(get("/credits").session(seconde)).andExpect(status().isForbidden());
    }

    @Test void annuaireEtFiltresApresInscriptionEtSuspension() throws Exception {
        int eleve=inscrire("student","annuaire-eleve@example.test");
        int prof=inscrire("teacher","annuaire-prof@example.test");
        web.perform(get("/admin/utilisateurs").with(user("1").roles("admin")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Élève "+eleve)))
                .andExpect(content().string(containsString("Professeur "+prof)))
                .andExpect(content().string(containsString("annuaire-eleve@example.test")))
                .andExpect(content().string(containsString("annuaire-prof@example.test")))
                .andExpect(content().string(containsString("admin@coursadis.test")))
                .andExpect(content().string(not(containsString("action=\"/admin/utilisateurs/1\""))));
        web.perform(post("/admin/utilisateurs/"+eleve).with(user("1").roles("admin")).with(csrf())
                .param("actif","false").param("role","student").param("q","annuaire"))
                .andExpect(redirectedUrl("/admin/utilisateurs?q=annuaire&role=student"));
        web.perform(get("/admin/utilisateurs").with(user("1").roles("admin"))
                .param("q","  ANNUAIRE  ").param("role","student").param("statut","suspendu"))
                .andExpect(content().string(containsString("annuaire-eleve@example.test")))
                .andExpect(content().string(containsString(">Suspendu</span>")))
                .andExpect(content().string(containsString(">Réactiver</button>")))
                .andExpect(content().string(not(containsString("annuaire-prof@example.test"))));
        web.perform(get("/admin/utilisateurs").with(user("1").roles("admin")).param("q","annuaire")
                .param("statut","actif"))
                .andExpect(content().string(not(containsString("annuaire-eleve@example.test"))))
                .andExpect(content().string(containsString("annuaire-prof@example.test")));
        statut(eleve,true);
        web.perform(get("/admin/utilisateurs").with(user("1").roles("admin"))
                .param("statut","actif").param("q","élève "+eleve))
                .andExpect(content().string(containsString("annuaire-eleve@example.test")))
                .andExpect(content().string(containsString(">Actif</span>")))
                .andExpect(content().string(containsString(">Suspendre</button>")));
    }

    @Test void toutesLesSessionsSontRevoqueesYComprisLesLiensDirects() throws Exception {
        String email="deux-sessions@example.test";
        int id=inscrire("student",email);
        var premiere=connecter(email);
        var seconde=connecter(email);
        statut(id,false);
        web.perform(get("/").session(premiere)).andExpect(redirectedUrl("/connexion?suspendu"));
        web.perform(get("/fichiers/1").session(seconde)).andExpect(redirectedUrl("/connexion?suspendu"));
        assertTrue(premiere.isInvalid());
        assertTrue(seconde.isInvalid());
        web.perform(get("/credits")).andExpect(redirectedUrlPattern("**/connexion"));
        web.perform(post("/connexion").with(csrf()).param("email",email).param("password",MOT))
                .andExpect(redirectedUrl("/connexion?suspendu"));
        web.perform(post("/connexion").with(csrf()).param("email",email).param("password","incorrect"))
                .andExpect(redirectedUrl("/connexion?erreur"));
    }

    @Test void changementDeStatutEnBaseBloqueAussiLesSessionsHorsRegistre() throws Exception {
        String email="controle@example.test";
        int id=inscrire("student",email);
        var session=connecter(email);
        db.modifier("UPDATE accounts_user SET is_active=0 WHERE id=?",id);
        web.perform(get("/credits").session(session)).andExpect(redirectedUrl("/connexion?suspendu"));
        assertTrue(session.isInvalid());
    }

    @Test void aucunAccesAdminPourEleveOuProfesseur() throws Exception {
        for (String role : new String[]{"student","teacher"}) {
            var compte=user(role.equals("student") ? "2" : "3").roles(role);
            for (String chemin : new String[]{"utilisateurs","offres","matieres"})
                web.perform(get("/admin/"+chemin).with(compte)).andExpect(status().isForbidden());
            web.perform(post("/admin/utilisateurs/1").with(compte).with(csrf()).param("actif","false"))
                    .andExpect(status().isForbidden());
        }
        assertEquals(1,db.nombre("SELECT is_active FROM accounts_user WHERE id=1"));
    }

    @Test void suspensionDeSoiEtRequeteSansCsrfRefusees() throws Exception {
        web.perform(post("/admin/utilisateurs/1").with(user("1").roles("admin")).with(csrf()).param("actif","false"))
                .andExpect(status().is(422));
        web.perform(post("/admin/utilisateurs/2").with(user("1").roles("admin")).param("actif","false"))
                .andExpect(status().isForbidden());
        assertEquals(2,db.nombre("SELECT count(*) FROM accounts_user WHERE id IN (1,2) AND is_active=1"));
    }

    @Test void inscriptionAdminInterditeEtRoleReluPourChaqueAcces() throws Exception {
        for (String role : new String[]{"admin","ADMIN"}) {
            web.perform(post("/inscription").with(csrf()).param("role",role).param("email","admin@example.test")
                    .param("password",MOT).param("confirmation",MOT)).andExpect(status().is(422));
        }
        assertEquals(0,db.nombre("SELECT count(*) FROM accounts_user WHERE email='admin@example.test'"));
        db.modifier("UPDATE accounts_user SET password=? WHERE id=1",encodeur.encode(MOT));
        var session=connecter("admin@coursadis.test");
        web.perform(get("/admin/utilisateurs").session(session)).andExpect(status().isOk());
        db.modifier("UPDATE accounts_user SET role='student' WHERE id=1");
        web.perform(get("/admin/utilisateurs").session(session)).andExpect(redirectedUrl("/connexion"));
        assertTrue(session.isInvalid());
        web.perform(get("/admin/utilisateurs").session(connecter("admin@coursadis.test"))).andExpect(status().isForbidden());
    }
}
