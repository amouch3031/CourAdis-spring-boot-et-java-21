package ma.coursadis;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.filter.OncePerRequestFilter;

/** Contrôle aussi les sessions déjà ouvertes et les accès directs aux fichiers. */
final class ControleCompte extends OncePerRequestFilter {
    private final Base db;
    private final SecurityContextLogoutHandler deconnexion = new SecurityContextLogoutHandler();

    ControleCompte(Base db) { this.db = db; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain suite)
            throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
            int id = Integer.parseInt(auth.getName());
            var lignes = db.liste("SELECT role,last_name,email,is_active FROM accounts_user WHERE id=?",id);
            var compte = lignes.isEmpty() ? null : lignes.getFirst();
            boolean suspendu = compte != null && !Integer.valueOf(1).equals(compte.get("is_active"));
            if (compte == null || suspendu ||
                    !auth.getAuthorities().contains(new SimpleGrantedAuthority("ROLE_"+compte.get("role")))) {
                deconnexion.logout(req,res,auth);
                res.sendRedirect(suspendu ? "/connexion?suspendu" : "/connexion");
                return;
            }
            req.setAttribute(Utilisateur.class.getName(),new Utilisateur(id,(String)compte.get("last_name"),
                    (String)compte.get("email"),(String)compte.get("role")));
        }
        suite.doFilter(req,res);
    }
}
