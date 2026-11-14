package ma.isga.stockflow.service;

import ma.isga.stockflow.model.Utilisateur;
import ma.isga.stockflow.repository.UtilisateurRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Charge le compte pour Spring Security (US-02).
 *
 * L'etat du compte est traduit en drapeaux UserDetails :
 *  - actif        -> enabled        (un compte desactive ne peut plus se connecter, US-01)
 *  - estVerrouille-> accountNonLocked (verrouillage apres 5 echecs, US-02)
 */
@Service
public class UtilisateurDetailsService implements UserDetailsService {

    private final UtilisateurRepository repository;

    public UtilisateurDetailsService(UtilisateurRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        Utilisateur u = repository.findByEmailIgnoreCase(email == null ? "" : email.trim())
                .orElseThrow(() -> new UsernameNotFoundException("Identifiants invalides."));

        return User.withUsername(u.getEmail())
                .password(u.getMotDePasse())
                .authorities(List.of(new SimpleGrantedAuthority(u.getRole().getAuthority())))
                .disabled(!u.isActif())
                .accountLocked(u.estVerrouille())
                .build();
    }
}
