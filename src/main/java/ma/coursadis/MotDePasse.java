package ma.coursadis;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;

/** Compatibilité avec les comptes PBKDF2 importés. Les nouveaux comptes utilisent bcrypt. */
public class MotDePasse implements PasswordEncoder {
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(12);

    public String encode(CharSequence mot) {
        Regle.verifier(mot.length() >= 10 && mot.toString().getBytes(StandardCharsets.UTF_8).length <= 72,
                "Choisis un mot de passe de 10 caractères au moins, limité à 72 octets.");
        return bcrypt.encode(mot);
    }

    public boolean matches(CharSequence mot, String empreinte) {
        if (empreinte.startsWith("$2")) return bcrypt.matches(mot, empreinte);
        if (!empreinte.startsWith("pbkdf2_sha256$")) return false;
        String[] parties = empreinte.split("[$]");
        if (parties.length != 4) return false;
        try {
            int tours = Integer.parseInt(parties[1]);
            if (tours <= 0 || tours > 5_000_000) return false;
            var spec = new PBEKeySpec(mot.toString().toCharArray(),
                    parties[2].getBytes(StandardCharsets.UTF_8), tours, 256);
            byte[] calcul = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return MessageDigest.isEqual(calcul, Base64.getDecoder().decode(parties[3]));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }
}
