package ma.coursadis;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.springframework.stereotype.Component;

@Component("dates")
public class Dates {
    public static final ZoneId MAROC = ZoneId.of("Africa/Casablanca");
    private static final DateTimeFormatter SQL = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");

    public static String maintenant() {
        return LocalDateTime.now(ZoneOffset.UTC).format(SQL);
    }

    public static String utc(LocalDateTime heureLocale) {
        return heureLocale.atZone(MAROC).withZoneSameInstant(ZoneOffset.UTC).format(SQL);
    }

    public static LocalDateTime locale(String utc) {
        return LocalDateTime.parse(utc.substring(0, 19), SQL)
                .atOffset(ZoneOffset.UTC).atZoneSameInstant(MAROC).toLocalDateTime();
    }

    public String format(String date, String motif) {
        return locale(date).format(DateTimeFormatter.ofPattern(motif, Locale.FRENCH));
    }

    public String jour(String date) {
        return format(date, "EEEE d MMMM");
    }

    public String heure(String date) {
        return format(date, "HH:mm");
    }

    public String prix(Number valeur) {
        return String.format(Locale.FRANCE, "%.2f", valeur.doubleValue()).replace(",00", "") + " MAD";
    }
}
