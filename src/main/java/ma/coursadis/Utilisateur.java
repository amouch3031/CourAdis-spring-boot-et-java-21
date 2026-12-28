package ma.coursadis;

public record Utilisateur(int id, String numero, String email, String role) {
    public boolean eleve() { return role.equals("student"); }
    public boolean prof() { return role.equals("teacher"); }
    public boolean admin() { return role.equals("admin"); }

    public String libelle() {
        return libelleRole(role);
    }

    public static String libelleRole(String role) {
        return switch (role) {
            case "student" -> "Élève";
            case "teacher" -> "Professeur";
            case "admin" -> "Administrateur";
            default -> throw new IllegalArgumentException("Rôle inconnu");
        };
    }

    public String initiales() {
        return libelle().substring(0, 1);
    }

    public String complet() {
        return admin() ? libelle() : libelle() + " " + numero;
    }
}
