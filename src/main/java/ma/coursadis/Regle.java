package ma.coursadis;

public class Regle extends RuntimeException {
    public Regle(String message) {
        super(message);
    }

    public static void verifier(boolean valide, String message) {
        if (!valide) throw new Regle(message);
    }

    public static String texte(String valeur, int limite) {
        verifier(valeur != null && !valeur.isBlank() && valeur.strip().length() <= limite,
                "Champ obligatoire, limité à " + limite + " caractères.");
        return valeur.strip();
    }
}
