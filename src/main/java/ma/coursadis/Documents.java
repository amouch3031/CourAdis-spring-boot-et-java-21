package ma.coursadis;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/** Les lignes de 256 Kio restent sous la limite des paquets de XAMPP, même après échappement. */
final class Documents {
    private static final int TAILLE=256*1024;

    static int ajouter(Base db, Integer id, String nom, byte[] contenu) {
        byte[] premier=Arrays.copyOf(contenu,Math.min(contenu.length,TAILLE));
        if (id==null) id=db.inserer("INSERT INTO learning_document(name,content) VALUES(?,?)",nom,premier);
        else db.modifier("INSERT INTO learning_document(id,name,content) VALUES(?,?,?)",id,nom,premier);
        for (int i=TAILLE;i<contenu.length;i+=TAILLE)
            db.modifier("INSERT INTO learning_document_part(document_id,part_no,content) VALUES(?,?,?)",
                    id,i/TAILLE,Arrays.copyOfRange(contenu,i,Math.min(i+TAILLE,contenu.length)));
        return id;
    }

    static byte[] lire(Base db,int id,byte[] premier) {
        if (premier.length<TAILLE) return premier;
        var resultat=new ByteArrayOutputStream();
        resultat.writeBytes(premier);
        for (var part:db.liste("SELECT content FROM learning_document_part WHERE document_id=? ORDER BY part_no",id))
            resultat.writeBytes((byte[])part.get("content"));
        return resultat.toByteArray();
    }
}
