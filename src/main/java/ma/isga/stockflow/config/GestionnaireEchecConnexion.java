package ma.isga.stockflow.config;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ma.isga.stockflow.model.Utilisateur;
import ma.isga.stockflow.service.UtilisateurService;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Echec de connexion (US-02).
 *
 * Le message reste volontairement generique ("identifiants invalides") : il ne
 * precise jamais si c'est l'email ou le mot de passe qui est faux. Seuls les cas
 * compte verrouille / compte desactive donnent un message specifique, car
 * l'utilisateur doit savoir quoi faire.
 */
@Component
public class GestionnaireEchecConnexion extends SimpleUrlAuthenticationFailureHandler {

    private final UtilisateurService service;

    public GestionnaireEchecConnexion(UtilisateurService service) {
        this.service = service;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request,
                                        HttpServletResponse response,
                                        AuthenticationException exception)
            throws IOException, ServletException {

        String email = request.getParameter("username");
        String code = "invalide";

        if (exception instanceof DisabledException) {
            code = "desactive";
        } else if (exception instanceof LockedException) {
            code = "verrouille";
        } else if (email != null && !email.isBlank()) {
            // Mauvais mot de passe : on incremente le compteur d'echecs.
            service.enregistrerEchec(email);
            if (service.estVerrouille(email)) {
                code = "verrouille";
            }
        }

        String cible = "/login?erreur=" + code;
        if (email != null && !email.isBlank()) {
            cible += "&u=" + URLEncoder.encode(email, StandardCharsets.UTF_8);
        }
        getRedirectStrategy().sendRedirect(request, response, cible);
    }

    /** Minutes restantes avant deverrouillage, pour l'affichage. */
    public static int minutesRestantes(Utilisateur u) {
        return Utilisateur.DUREE_VERROUILLAGE_MINUTES;
    }
}
