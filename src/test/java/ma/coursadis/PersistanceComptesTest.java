package ma.coursadis;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

class PersistanceComptesTest {
    private static final String MOT = "ExempleLocal123";

    private ConfigurableApplicationContext demarrer(Path fichier, boolean initialiser) {
        return new SpringApplicationBuilder(CoursAdis.class).run(
                "--server.address=127.0.0.1", "--server.port=0", "--spring.main.banner-mode=off",
                "--spring.datasource.url=jdbc:sqlite:"+fichier.toAbsolutePath().toString().replace('\\','/')+"?foreign_keys=on",
                "--spring.datasource.hikari.connection-init-sql=SELECT 1",
                "--spring.sql.init.mode="+(initialiser ? "always" : "never"),
                "--coursadis.source=", "--coursadis.invite="+MOT);
    }

    private MockMvc client(ConfigurableApplicationContext app) {
        return MockMvcBuilders.webAppContextSetup((WebApplicationContext)app).apply(springSecurity()).build();
    }

    @Test void suspensionConserveeApresRedemarrage(@TempDir Path dossier) throws Exception {
        var fichier=dossier.resolve("test.sqlite");
        try (var app=demarrer(fichier,true)) {
            client(app).perform(post("/admin/utilisateurs/2").with(user("1").roles("admin")).with(csrf())
                    .param("actif","false")).andExpect(redirectedUrl("/admin/utilisateurs"));
        }
        // Deuxième démarrage sur le même fichier, sans initialisation du schéma.
        try (var app=demarrer(fichier,false)) {
            var web=client(app);
            assertEquals(0,app.getBean(Base.class).nombre("SELECT is_active FROM accounts_user WHERE id=2"));
            web.perform(post("/connexion").with(csrf()).param("email","eleve@coursadis.test").param("password",MOT))
                    .andExpect(redirectedUrl("/connexion?suspendu"));
            web.perform(post("/admin/utilisateurs/2").with(user("1").roles("admin")).with(csrf())
                    .param("actif","true")).andExpect(redirectedUrl("/admin/utilisateurs"));
            web.perform(post("/connexion").with(csrf()).param("email","eleve@coursadis.test").param("password",MOT))
                    .andExpect(redirectedUrl("/"));
        }
    }
}
