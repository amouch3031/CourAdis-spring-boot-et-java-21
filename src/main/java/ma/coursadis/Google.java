package ma.coursadis;

import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;

/** Un identifiant Google vérifié est associé à un compte par son identifiant stable (sub). */
@Service
public class Google {
    private static final String NONCE="google.nonce";
    private final Base db;
    private final Inscription inscription;
    private final String client;
    private final JwtDecoder decodeur;

    public Google(Base db, Inscription inscription, JwtDecoder decodeur,
                  @Value("${coursadis.google-client-id:}") String client,
                  @Value("${coursadis.invite:}") String invitation) {
        this.db=db;
        this.inscription=inscription;
        this.client=invitation.isBlank() && client.matches("[A-Za-z0-9_-]+[.]apps[.]googleusercontent[.]com")
                ? client : "";
        this.decodeur=decodeur;
    }

    public void preparer(HttpServletRequest req,Model page) {
        if (client.isEmpty()) return;
        var session=req.getSession();
        if (session.getAttribute(NONCE)==null) session.setAttribute(NONCE,UUID.randomUUID().toString());
        page.addAttribute("googleClient",client);
        page.addAttribute("googleNonce",session.getAttribute(NONCE));
    }

    static void verifier(Jwt jeton,String client,String nonce) {
        String issuer=jeton.getClaimAsString("iss");
        String email=jeton.getClaimAsString("email");
        if (client.isBlank() || nonce==null || !nonce.equals(jeton.getClaimAsString("nonce"))
                || !("https://accounts.google.com".equals(issuer) || "accounts.google.com".equals(issuer))
                || jeton.getAudience()==null || !jeton.getAudience().equals(List.of(client))
                || (jeton.hasClaim("azp") && !client.equals(jeton.getClaimAsString("azp")))
                || jeton.getExpiresAt()==null || !jeton.getExpiresAt().isAfter(java.time.Instant.now())
                || jeton.getSubject()==null || jeton.getSubject().isBlank() || jeton.getSubject().length()>255
                || !Boolean.TRUE.equals(jeton.getClaimAsBoolean("email_verified"))
                || email==null || !email.matches("[^ @]+@[^ @]+[.][^ @]+") || email.length()>254)
            throw new BadCredentialsException("Identité Google non vérifiée.");
    }

    private Jwt identite(HttpServletRequest req) {
        var session=req.getSession(false);
        String valeur=req.getParameter("credential");
        if (client.isEmpty() || session==null || valeur==null || valeur.isBlank() || valeur.length()>16384)
            throw new BadCredentialsException("Connexion Google indisponible.");
        String nonce=(String)session.getAttribute(NONCE);
        session.removeAttribute(NONCE);
        try {
            Jwt jeton=decodeur.decode(valeur);
            verifier(jeton,client,nonce);
            return jeton;
        } catch (JwtException | IllegalArgumentException e) {
            throw new BadCredentialsException("Identité Google non vérifiée.");
        }
    }

    @Transactional
    public String ouvrir(HttpServletRequest req) {
        Jwt jeton=identite(req);
        var dejaLie=db.liste("SELECT email FROM accounts_google JOIN accounts_user ON id=user_id WHERE subject=?",jeton.getSubject());
        if (!dejaLie.isEmpty()) return (String)dejaLie.getFirst().get("email");
        String email=jeton.getClaimAsString("email").toLowerCase(Locale.ROOT);
        if (db.nombre("SELECT count(*) FROM accounts_user WHERE email=?",email)>0) throw new AssociationRequise();
        String role="teacher".equals(req.getParameter("role")) ? "teacher" : "student";
        // Le marqueur ! ne permet aucune connexion par mot de passe.
        int id=inscription.creer(role,email,"!");
        if (id==0) throw new AssociationRequise();
        db.modifier("INSERT INTO accounts_google(user_id,subject) VALUES(?,?)",id,jeton.getSubject());
        return email;
    }

    public boolean lie(int utilisateur) {
        return db.nombre("SELECT count(*) FROM accounts_google WHERE user_id=?",utilisateur)>0;
    }

    @Transactional
    public void associer(HttpServletRequest req,Utilisateur moi) {
        var jeton=identite(req);
        Regle.verifier(moi.email().equalsIgnoreCase(jeton.getClaimAsString("email")),
                "Choisis le compte Google qui utilise ton adresse CoursAdis.");
        db.modifier("INSERT INTO accounts_google(user_id,subject) VALUES(?,?)",moi.id(),jeton.getSubject());
    }

    static class AssociationRequise extends BadCredentialsException {
        AssociationRequise() { super("Connecte-toi une première fois avec ton mot de passe CoursAdis."); }
    }
}
