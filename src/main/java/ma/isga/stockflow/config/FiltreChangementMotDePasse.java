package ma.isga.stockflow.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ma.isga.stockflow.service.UtilisateurService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * Tant qu'un utilisateur doit changer son mot de passe, toutes les pages de
 * l'application le renvoient vers /changer-mot-de-passe.
 *
 * C'est ce filtre qui rend le changement reellement obligatoire : il ne suffit
 * pas de rediriger apres le login, sinon l'utilisateur pourrait saisir une URL
 * a la main pour contourner l'ecran.
 */
@Component
public class FiltreChangementMotDePasse extends OncePerRequestFilter {

    private static final String URL_CHANGEMENT = "/changer-mot-de-passe";

    private static final Set<String> CHEMINS_AUTORISES = Set.of(
            URL_CHANGEMENT, "/login", "/logout", "/acces-refuse");

    private final UtilisateurService service;

    public FiltreChangementMotDePasse(UtilisateurService service) {
        this.service = service;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String chemin = request.getRequestURI().substring(request.getContextPath().length());

        boolean authentifie = auth != null
                && auth.isAuthenticated()
                && !"anonymousUser".equals(auth.getPrincipal());

        if (authentifie && !estExclu(chemin)) {
            boolean doitChanger = service.parEmail(auth.getName())
                    .map(u -> u.isDoitChangerMotDePasse())
                    .orElse(false);

            if (doitChanger) {
                response.sendRedirect(request.getContextPath() + URL_CHANGEMENT);
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private boolean estExclu(String chemin) {
        return CHEMINS_AUTORISES.contains(chemin)
                || chemin.startsWith("/css/")
                || chemin.startsWith("/js/")
                || chemin.startsWith("/images/")
                || chemin.startsWith("/webjars/")
                || chemin.equals("/favicon.ico")
                || chemin.startsWith("/actuator/");
    }
}
