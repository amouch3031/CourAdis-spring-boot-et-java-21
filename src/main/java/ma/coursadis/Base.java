package ma.coursadis;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.ColumnMapRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import java.sql.*;
import java.util.List;
import java.util.Map;

/** Requêtes paramétrées. Les transactions sont délimitées dans les services. */
@Repository
public class Base {
    private final JdbcTemplate jdbc;
    private final boolean compatibleMySQL;
    private final ColumnMapRowMapper lignes = new ColumnMapRowMapper() {
        @Override
        protected Object getColumnValue(ResultSet resultat, int colonne) throws SQLException {
            // Les dates SQL sont conservées en UTC, sans conversion par le fuseau du pilote.
            if (resultat.getMetaData().getColumnType(colonne)==Types.TIMESTAMP) {
                String date=resultat.getString(colonne);
                return date==null ? null : date.substring(0,19);
            }
            Object valeur=super.getColumnValue(resultat,colonne);
            if (valeur instanceof java.math.BigDecimal n) return n.setScale(Math.max(0,n.stripTrailingZeros().scale()));
            if (valeur instanceof Byte || valeur instanceof Short) return ((Number)valeur).intValue();
            return valeur;
        }
    };

    public Base(JdbcTemplate jdbc, @Value("${spring.datasource.url}") String url) {
        this.jdbc=jdbc;
        this.compatibleMySQL=url.startsWith("jdbc:mariadb:");
    }

    public boolean compatibleMySQL() { return compatibleMySQL; }

    public List<Map<String,Object>> liste(String sql, Object... params) {
        return jdbc.query(sql,lignes,params);
    }

    public Map<String,Object> ligne(String sql, Object... params) {
        var resultats=liste(sql,params);
        Regle.verifier(!resultats.isEmpty(),"Cet élément est introuvable ou n’est plus disponible.");
        return resultats.getFirst();
    }

    public int nombre(String sql, Object... params) {
        return jdbc.queryForObject(sql,Integer.class,params);
    }

    public int modifier(String sql, Object... params) {
        return jdbc.update(sql,params);
    }

    public int inserer(String sql, Object... params) {
        if (!compatibleMySQL) return nombre(sql+" RETURNING id",params);
        var cle=new GeneratedKeyHolder();
        jdbc.update(connexion -> {
            var requete=connexion.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS);
            for (int i=0;i<params.length;i++) requete.setObject(i+1,params[i]);
            return requete;
        },cle);
        return java.util.Objects.requireNonNull(cle.getKey()).intValue();
    }
}
