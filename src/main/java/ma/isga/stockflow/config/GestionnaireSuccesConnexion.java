package ma.isga.stockflow.config;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ma.isga.stockflow.service.UtilisateurService;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Connexion reussie (US-02) : remise a zero des compteurs d'echec et
 * redirection immediate vers le changement de mot de passe si celui-ci
 * est impose (compte initial ou reinitialise par un administrateur).
 */
@Component
public class GestionnaireSuccesConnexion extends SavedRequestAwareAuthenticationSuccessHandler {

    private final UtilisateurService service;

    public GestionnaireSuccesConnexion(UtilisateurService service) {
        this.service = service;
        setDefaultTargetUrl("/");
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication)
            throws ServletException, IOException {

        String email = authentication.getName();
        service.enregistrerSucces(email);

        boolean doitChanger = service.parEmail(email)
                .map(u -> u.isDoitChangerMotDePasse())
                .orElse(false);

        if (doitChanger) {
            getRedirectStrategy().sendRedirect(request, response, "/changer-mot-de-passe");
            return;
        }
        super.onAuthenticationSuccess(request, response, authentication);
    }
}
