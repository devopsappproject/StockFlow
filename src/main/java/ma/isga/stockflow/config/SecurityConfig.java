package ma.isga.stockflow.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Configuration de securite.
 *
 * US-02 : formulaire de connexion, mots de passe haches en BCrypt.
 * US-03 : deconnexion et expiration de session (30 min, cf. application.properties).
 * US-05 : autorisations par role verifiees cote serveur + page 403 explicite.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** BCrypt : les mots de passe ne sont jamais stockes en clair (US-02). */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           GestionnaireSuccesConnexion succes,
                                           GestionnaireEchecConnexion echec,
                                           FiltreChangementMotDePasse filtreChangement)
            throws Exception {

        http
            .authorizeHttpRequests(auth -> auth
                // Observabilite : endpoints techniques accessibles sans authentification.
                .requestMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                .requestMatchers("/login", "/css/**", "/js/**", "/images/**", "/favicon.ico").permitAll()
                // US-05 : la gestion des comptes est reservee aux administrateurs.
                .requestMatchers("/utilisateurs/**").hasRole("ADMINISTRATEUR")
                .requestMatchers("/administration/**").hasRole("ADMINISTRATEUR")
                // Consultation des produits : administrateurs et gestionnaires.
                .requestMatchers("/produits/**").hasAnyRole("ADMINISTRATEUR", "GESTIONNAIRE")
                .requestMatchers("/commandes/**").hasAnyRole("ADMINISTRATEUR", "GESTIONNAIRE")
                .requestMatchers("/alertes/**").hasAnyRole("ADMINISTRATEUR", "GESTIONNAIRE")
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/login")
                .loginProcessingUrl("/login")
                .usernameParameter("username")
                .passwordParameter("password")
                .successHandler(succes)
                .failureHandler(echec)
                .permitAll()
            )
            // US-03 : bouton de deconnexion disponible sur toutes les pages.
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/login?deconnexion")
                .invalidateHttpSession(true)
                .clearAuthentication(true)
                .deleteCookies("JSESSIONID")
                .permitAll()
            )
            // US-03 : apres expiration, toute page protegee redirige vers la connexion.
            .sessionManagement(session -> session
                .invalidSessionUrl("/login?expiree")
                .maximumSessions(1)
                .expiredUrl("/login?expiree")
            )
            // US-05 : acces non autorise -> 403 avec un message explicite.
            .exceptionHandling(ex -> ex.accessDeniedPage("/acces-refuse"))
            .addFilterAfter(filtreChangement, UsernamePasswordAuthenticationFilter.class);

        // Remarque : la protection CSRF reste active (valeur par defaut de Spring
        // Security). Les formulaires Thymeleaf envoient automatiquement le jeton.
        return http.build();
    }
}
