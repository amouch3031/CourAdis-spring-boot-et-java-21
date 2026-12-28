package ma.coursadis;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"coursadis.source=aucun","spring.sql.init.mode=always",
        "coursadis.google-client-id=test.apps.googleusercontent.com",
        "spring.datasource.hikari.connection-init-sql=SELECT 1", "spring.datasource.url=jdbc:sqlite::memory:?foreign_keys=on"})
@AutoConfigureMockMvc
@Transactional
class CoursAdisTest {
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    org.springframework.security.oauth2.jwt.JwtDecoder decodeur;

    @Autowired Base db;
    @Autowired Planning planning;
    @Autowired Portefeuille credits;
    @Autowired ProfilPedagogique profils;
    @Autowired MockMvc web;

    private final Utilisateur prof=new Utilisateur(3,"1","prof@coursadis.test","teacher");
    private final Utilisateur eleve=new Utilisateur(2,"1","eleve@coursadis.test","student");
    private int libre() { return db.nombre("SELECT min(id) FROM libres WHERE teacher_id=3"); }

    private org.springframework.security.oauth2.jwt.Jwt identite(String nonce,String email) {
        return org.springframework.security.oauth2.jwt.Jwt.withTokenValue("simulation")
                .header("alg","RS256").issuer("https://accounts.google.com").subject("identifiant-test")
                .audience(java.util.List.of("test.apps.googleusercontent.com"))
                .expiresAt(java.time.Instant.now().plusSeconds(90))
                .claim("given_name","Prénom privé").claim("family_name","Nom privé")
                .claim("email_verified",true).claim("email",email).claim("nonce",nonce).build();
    }

    @Test void googleNouvelEleveEtSession() throws Exception {
        var session=new org.springframework.mock.web.MockHttpSession();
        web.perform(get("/connexion").session(session)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-client=")));
        String nonce=(String)session.getAttribute("google.nonce");
        assertNotNull(nonce);
        org.mockito.Mockito.when(decodeur.decode("simulation")).thenReturn(identite(nonce,"nouveau@example.test"));
        web.perform(post("/connexion/google").session(session).with(csrf()).param("credential","simulation").param("role","admin"))
                .andExpect(redirectedUrl("/"));
        web.perform(get("/credits").session(session)).andExpect(status().isOk());
        assertEquals(1,db.nombre("SELECT count(*) FROM accounts_google JOIN accounts_user ON user_id=id WHERE role='student'"));
        assertEquals(1,db.nombre("SELECT count(*) FROM accounts_google JOIN accounts_user ON user_id=id WHERE first_name='Élève' AND last_name=CAST(id AS CHAR)"));
        assertNull(session.getAttribute("google.nonce"));
    }

    @Test void googleCompteExistantEtConfirmation() throws Exception {
        var session=new org.springframework.mock.web.MockHttpSession();
        web.perform(get("/connexion").session(session));
        org.mockito.Mockito.when(decodeur.decode("existant")).thenReturn(identite((String)session.getAttribute("google.nonce"),eleve.email()));
        web.perform(post("/connexion/google").session(session).with(csrf()).param("credential","existant"))
                .andExpect(redirectedUrl("/connexion?association"));
        assertEquals(0,db.nombre("SELECT count(*) FROM accounts_google"));
        web.perform(get("/profil").session(session).with(user("2").roles("student"))).andExpect(status().isOk());
        org.mockito.Mockito.when(decodeur.decode("lier")).thenReturn(identite((String)session.getAttribute("google.nonce"),eleve.email()));
        web.perform(post("/profil/google").with(user("2").roles("student")).session(session).with(csrf()).param("credential","lier"))
                .andExpect(redirectedUrl("/profil"));
        assertEquals(2,db.nombre("SELECT user_id FROM accounts_google"));
    }

    @Test void googleRefuseUnCompteLieSuspendu() throws Exception {
        db.modifier("INSERT INTO accounts_google(user_id,subject) VALUES(2,'identifiant-test')");
        db.modifier("UPDATE accounts_user SET is_active=0 WHERE id=2");
        var session=new org.springframework.mock.web.MockHttpSession();
        web.perform(get("/connexion").session(session)).andExpect(status().isOk());
        org.mockito.Mockito.when(decodeur.decode("suspendu")).thenReturn(
                identite((String)session.getAttribute("google.nonce"),eleve.email()));
        web.perform(post("/connexion/google").session(session).with(csrf()).param("credential","suspendu"))
                .andExpect(redirectedUrl("/connexion?suspendu"));
        web.perform(get("/credits").session(session)).andExpect(redirectedUrlPattern("**/connexion"));
    }

    @Test void googleNonceAudienceEtCsrf() throws Exception {
        var jeton=identite("unique","exemple@example.test");
        assertThrows(org.springframework.security.authentication.BadCredentialsException.class,
                () -> Google.verifier(jeton,"autre","unique"));
        assertThrows(org.springframework.security.authentication.BadCredentialsException.class,
                () -> Google.verifier(jeton,"test.apps.googleusercontent.com","ancien"));
        web.perform(post("/connexion/google")).andExpect(status().isForbidden());
    }

    @Test void comptesImportes() {
        String h="pbkdf2_sha256$10000$exemple00001$rMLBP90VdP7oLVjGEfNw+sVbDxfmPqJnb3RAmuTvY6I=";
        assertTrue(new MotDePasse().matches("simple-test-fictif",h));
        assertFalse(new MotDePasse().matches("autre",h));
    }

    @Test void inscriptionSansPrivilege() throws Exception {
        web.perform(post("/inscription").with(csrf()).param("role","admin").param("email","test@example.org"))
                .andExpect(status().isUnprocessableEntity());
        assertEquals(1,db.nombre("SELECT count(*) FROM accounts_user WHERE role='admin'"));
        web.perform(post("/inscription").with(csrf()).param("role","student").param("email","test@example.org")
                .param("password","CompteExemple123")
                .param("confirmation","CompteExemple123")).andExpect(redirectedUrl("/connexion?cree"));
        web.perform(post("/connexion").with(csrf()).param("email","test@example.org").param("password","CompteExemple123"))
                .andExpect(redirectedUrl("/"));
    }

    @Test void compteSansNomPersonnel() throws Exception {
        web.perform(get("/inscription")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("name=\"prenom\""))));
        web.perform(post("/inscription").with(csrf()).param("role","teacher")
                .param("prenom","Ancien").param("nom","Formulaire").param("email","prof-test@example.test")
                .param("password","CompteExemple123").param("confirmation","CompteExemple123"))
                .andExpect(redirectedUrl("/connexion?cree"));
        var compte=db.ligne("SELECT * FROM accounts_user WHERE email='prof-test@example.test'");
        String id=compte.get("id").toString();
        assertEquals("Professeur",compte.get("first_name"));
        assertEquals(id,compte.get("last_name"));
        web.perform(post("/profil").with(csrf()).with(user(id).roles("teacher"))
                .param("prenom","Nouveau").param("nom","Nom").param("actuel","CompteExemple123")
                .param("email","prof-test@example.test"))
                .andExpect(redirectedUrl("/profil"));
        assertEquals(compte,db.ligne("SELECT * FROM accounts_user WHERE id=?",id));
        web.perform(get("/profil").with(user(id).roles("teacher")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Professeur "+id)))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("name=\"prenom\""))));
    }

    @Test void adressesVisiblesUniquementDansAdministration() throws Exception {
        web.perform(get("/admin/utilisateurs").with(user("1").roles("admin")))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Professeur 1")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Élève 1")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("eleve@coursadis.test")));
        web.perform(get("/eleves").with(user("3").roles("teacher")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("eleve@coursadis.test"))));
        web.perform(get("/recherche").param("nom","Professeur 1").with(user("2").roles("student")))
                .andExpect(model().attribute("profs",org.hamcrest.Matchers.hasSize(1)));
        web.perform(get("/eleves").with(user("3").roles("teacher")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Élève 1")));
    }

    @Test void inscriptionAvecAdresseDejaUtilisee() throws Exception {
        var compte=db.ligne("SELECT * FROM accounts_user WHERE id=2");
        int total=db.nombre("SELECT count(*) FROM accounts_user");
        for (String adresse : new String[]{"eleve@coursadis.test","ELEVE@CoursAdis.test"}) {
            web.perform(post("/inscription").with(csrf()).param("role","teacher").param("email",adresse)
                    .param("prenom","Compte").param("nom","Test").param("password","EssaiInscription42")
                    .param("confirmation","EssaiInscription42"))
                    .andExpect(status().isConflict()).andExpect(view().name("inscription"))
                    .andExpect(model().attribute("role","teacher")).andExpect(model().attribute("email",adresse))
                    .andExpect(model().attributeDoesNotExist("password","confirmation"))
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("Cette adresse e-mail est déjà utilisée.")))
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("EssaiInscription42"))));
        }
        assertEquals(total,db.nombre("SELECT count(*) FROM accounts_user"));
        assertEquals(compte,db.ligne("SELECT * FROM accounts_user WHERE id=2"));
        assertEquals(0,db.nombre("SELECT count(*) FROM accounts_teacher WHERE user_id=2"));
    }

    @Test void accesEtProtectionFormulaires() throws Exception {
        web.perform(get("/admin/utilisateurs").with(user("2").roles("student"))).andExpect(status().isForbidden());
        web.perform(post("/reservation").with(user("2").roles("student"))).andExpect(status().isForbidden());
        web.perform(get("/credits").with(user("2").roles("student"))).andExpect(status().isOk());
        web.perform(get("/").with(user("3").roles("teacher"))).andExpect(status().isOk());
        web.perform(get("/admin/offres").with(user("1").roles("admin"))).andExpect(status().isOk());
    }

    @Test void rechercheSansDateEtParMatiere() throws Exception {
        web.perform(get("/recherche").with(user("2").roles("student")))
                .andExpect(status().isOk()).andExpect(model().attribute("profs",org.hamcrest.Matchers.hasSize(3)));
        web.perform(get("/recherche").param("matiere","1").with(user("2").roles("student")))
                .andExpect(status().isOk()).andExpect(model().attribute("profs",org.hamcrest.Matchers.hasSize(1)));
    }

    @Test void reservationConfirmationEtRemboursement() {
        int avant=credits.disponible(2);
        int id=planning.reserver(2,libre(),1);
        assertEquals(avant-1,credits.disponible(2));
        assertEquals(avant+1,credits.solde(2));
        planning.changer(prof,id,"confirmer");
        assertEquals(avant,credits.solde(2));
        assertEquals(avant-1,credits.disponible(2));
        planning.changer(eleve,id,"annuler");
        assertEquals(avant,credits.disponible(2));
        assertEquals(2,db.nombre("SELECT count(*) FROM billing_coursecredit WHERE course_id=?",id));
    }

    @Test void refusSansDebit() {
        int avant=credits.solde(2);
        int id=planning.reserver(2,libre(),1);
        planning.changer(prof,id,"annuler");
        assertEquals(avant,credits.solde(2));
        assertEquals(0,db.nombre("SELECT count(*) FROM billing_coursecredit WHERE course_id=?",id));
    }

    @Test void aucunDoubleDebit() {
        int id=planning.reserver(2,libre(),1);
        planning.changer(prof,id,"confirmer");
        assertThrows(Regle.class,()->planning.changer(prof,id,"confirmer"));
        assertEquals(1,db.nombre("SELECT count(*) FROM billing_coursecredit WHERE course_id=?",id));
    }

    @Test void impossibleDeReserverDeuxFois() {
        int plage=libre();
        planning.reserver(2,plage,1);
        assertThrows(Regle.class,()->planning.reserver(2,plage,1));
    }

    @Test void creditInsuffisant() {
        db.modifier("UPDATE billing_coursecredit SET delta=6 WHERE purchase_id IS NOT NULL");
        assertEquals(0,credits.disponible(2));
        int plage=libre();
        assertThrows(Regle.class,()->planning.reserver(2,plage,1));
    }

    @Test void bonneMatiereObligatoire() {
        int plage=libre();
        assertThrows(Regle.class,()->planning.reserver(2,plage,3));
    }

    @Test void chevauchementInterditBornesCommunesPermises() {
        LocalDateTime debut=LocalDateTime.now(Dates.MAROC).plusDays(38);
        String url="https://example.org/classe";
        planning.publier(3,debut,debut.plusHours(1),url);
        planning.publier(3,debut.plusHours(1),debut.plusHours(2),url);
        assertThrows(Regle.class,()->planning.publier(3,debut.plusMinutes(30),debut.plusHours(2),url));
    }

    @Test void expirationEtFinAutomatiques() {
        db.modifier("""
            UPDATE lessons_availability SET start=datetime('now','-2 hours'),end=datetime('now','-1 hour')
            WHERE id IN (SELECT slot_id FROM lessons_course WHERE id IN (4,6))
            """);
        planning.synchroniser();
        assertEquals("completed",planning.cours(eleve,4).get("status"));
        assertEquals("cancelled",planning.cours(eleve,6).get("status"));
        assertEquals(7,credits.disponible(2));
    }

    @Test void offreModifieeRefusee() {
        assertThrows(Regle.class,()->credits.acheter(2,1,1,BigDecimal.ONE,"test"));
    }

    @Test void achatUnique() {
        int avant=credits.solde(2);
        String jeton=UUID.randomUUID().toString();
        credits.acheter(2,1,1,BigDecimal.valueOf(100),jeton);
        assertThrows(org.springframework.dao.DataAccessException.class,()->credits.acheter(2,1,1,BigDecimal.valueOf(100),jeton));
        assertEquals(avant+1,credits.solde(2));
    }

    @Test void seulLeProfesseurDuCoursPeutConfirmer() {
        assertThrows(AccessDeniedException.class,()->planning.changer(eleve,6,"confirmer"));
    }

    @Test void noteEtDocumentPrive() throws Exception {
        var fichier=new MockMultipartFile("fichier","aide.txt","text/plain","calcul".getBytes());
        web.perform(multipart("/suivi/3/depot").file(fichier).with(csrf()).with(user("3").roles("teacher"))
                .param("type","evaluation").param("titre","Calcul").param("description","À revoir").param("note","2"))
                .andExpect(redirectedUrl("/cours/3"));
        assertEquals("support",profils.categorie(2));
        web.perform(get("/fichiers/1").with(user("2").roles("student"))).andExpect(content().bytes("calcul".getBytes()));
        web.perform(get("/fichiers/1").with(user("4").roles("teacher"))).andExpect(status().isForbidden());
        web.perform(get("/fichiers/1").with(user("1").roles("admin"))).andExpect(status().isForbidden());
    }

    @Test void noteHorsLimitesRefusee() throws Exception {
        web.perform(post("/suivi/3/depot").with(csrf()).with(user("3").roles("teacher"))
                .param("type","evaluation").param("titre","Calcul").param("description","").param("note","21"))
                .andExpect(status().isUnprocessableEntity());
        assertEquals(1,db.nombre("SELECT count(*) FROM learning_evaluation"));
    }
}
