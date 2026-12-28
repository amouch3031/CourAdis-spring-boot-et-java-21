package ma.coursadis;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@ControllerAdvice
public class Pages {
    private final Base db;
    private final Planning planning;
    public Pages(Base db, Planning planning) { this.db=db; this.planning=planning; }

    @ModelAttribute(value="moi",binding=false)
    public Utilisateur charger(Model page, HttpServletRequest req) {
        var moi=(Utilisateur)req.getAttribute(Utilisateur.class.getName());
        if (moi==null) return null;
        planning.synchroniser();
        page.addAttribute("alertes",db.nombre("SELECT count(*) FROM accounts_notification WHERE user_id=? AND `read`=0",moi.id()));
        page.addAttribute("chemin",req.getRequestURI());
        page.addAttribute("maintenant",Dates.maintenant());
        return moi;
    }

    @ExceptionHandler({Regle.class,DataIntegrityViolationException.class,MaxUploadSizeExceededException.class})
    public String erreur(Exception e, Model page, HttpServletResponse reponse) {
        reponse.setStatus(422);
        String message = e instanceof Regle ? e.getMessage() : e instanceof MaxUploadSizeExceededException
                ? "Le fichier dépasse la limite de 3 Mo." : "Cet élément existe déjà ou n’est plus disponible.";
        page.addAttribute("message",message);
        return "error";
    }
}
