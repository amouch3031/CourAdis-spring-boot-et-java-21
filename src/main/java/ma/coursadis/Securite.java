package ma.coursadis;

import java.util.Locale;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.authentication.*;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.session.HttpSessionEventPublisher;

@Configuration
public class Securite {
    @Bean
    org.springframework.security.oauth2.jwt.JwtDecoder googleDecoder() {
        return org.springframework.security.oauth2.jwt.NimbusJwtDecoder
                .withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build();
    }

    @Bean
    PasswordEncoder motsDePasse() { return new MotDePasse(); }

    @Bean
    SessionRegistry sessions() { return new SessionRegistryImpl(); }

    @Bean
    HttpSessionEventPublisher evenementsSession() { return new HttpSessionEventPublisher(); }

    @Bean
    UserDetailsService comptes(Base db) {
        return adresse -> {
            var lignes = db.liste("SELECT * FROM accounts_user WHERE email=?", adresse.strip().toLowerCase(Locale.ROOT));
            if (lignes.isEmpty()) throw new UsernameNotFoundException("Compte inconnu");
            var u = lignes.getFirst();
            return User.withUsername(u.get("id").toString()).password((String) u.get("password"))
                    .roles((String) u.get("role")).disabled(!Integer.valueOf(1).equals(u.get("is_active"))).build();
        };
    }

    @Bean
    SecurityFilterChain acces(HttpSecurity http, Google google, UserDetailsService comptes,
                             Base db, SessionRegistry sessions, PasswordEncoder mots) throws Exception {
        http.authorizeHttpRequests(a -> a
                .requestMatchers("/connexion", "/inscription", "/style.css", "/app.js", "/*.svg", "/error").permitAll()
                .requestMatchers("/admin/**").hasRole("admin")
                .requestMatchers("/recherche", "/professeurs/**", "/reservation", "/credits/**").hasRole("student")
                .requestMatchers("/disponibilites/**", "/eleves", "/suivi/**").hasRole("teacher")
                .requestMatchers("/ressources", "/fichiers/**").hasAnyRole("teacher","student")
                .anyRequest().authenticated())
            .formLogin(f -> f.loginPage("/connexion").usernameParameter("email")
                    .defaultSuccessUrl("/", true).failureHandler((req,res,e) -> {
                        // Ne révéler la suspension qu'au titulaire du mot de passe.
                        boolean suspendu = e instanceof DisabledException && req.getParameter("password") != null &&
                                mots.matches(req.getParameter("password"),comptes.loadUserByUsername(req.getParameter("email")).getPassword());
                        res.sendRedirect(suspendu ? "/connexion?suspendu" : "/connexion?erreur");
                    }))
            .logout(l -> l.logoutUrl("/deconnexion").logoutSuccessUrl("/connexion"))
            .sessionManagement(s -> s.maximumSessions(8).sessionRegistry(sessions)
                    .expiredSessionStrategy(event -> {
                        var compte=(UserDetails)event.getSessionInformation().getPrincipal();
                        boolean suspendu=db.nombre("SELECT count(*) FROM accounts_user WHERE id=? AND is_active=0",
                                Integer.parseInt(compte.getUsername()))>0;
                        event.getResponse().sendRedirect(suspendu ? "/connexion?suspendu" : "/connexion");
                    }));
        http.addFilterBefore(new ControleCompte(db), AuthorizationFilter.class);
        http.with(new ConnexionGoogle(google,comptes),c -> {});
        return http.build();
    }

    // Même protection CSRF, renouvellement de session et droits que le formulaire local.
    private static class ConnexionGoogle extends AbstractHttpConfigurer<ConnexionGoogle,HttpSecurity> {
        private final Google google;
        private final UserDetailsService comptes;
        ConnexionGoogle(Google google,UserDetailsService comptes) {
            this.google=google;
            this.comptes=comptes;
        }
        @Override public void configure(HttpSecurity http) {
            var filtre=new AbstractAuthenticationProcessingFilter(
                    req -> req.getMethod().equals("POST") && req.getRequestURI().equals(req.getContextPath()+"/connexion/google"),
                    http.getSharedObject(AuthenticationManager.class)) {
                @Override public Authentication attemptAuthentication(HttpServletRequest req,HttpServletResponse res) {
                    var compte=comptes.loadUserByUsername(google.ouvrir(req));
                    if (!compte.isEnabled()) throw new DisabledException("Compte suspendu.");
                    return UsernamePasswordAuthenticationToken.authenticated(compte,null,compte.getAuthorities());
                }
            };
            filtre.setSessionAuthenticationStrategy(http.getSharedObject(SessionAuthenticationStrategy.class));
            filtre.setSecurityContextRepository(http.getSharedObject(SecurityContextRepository.class));
            filtre.setAuthenticationSuccessHandler(new SimpleUrlAuthenticationSuccessHandler("/"));
            filtre.setAuthenticationFailureHandler((req,res,e) -> res.sendRedirect(
                    e instanceof DisabledException ? "/connexion?suspendu" :
                    e instanceof Google.AssociationRequise ? "/connexion?association" : "/connexion?googleErreur"));
            http.addFilterBefore(filtre,UsernamePasswordAuthenticationFilter.class);
        }
    }
}
