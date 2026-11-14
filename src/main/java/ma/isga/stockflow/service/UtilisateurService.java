package ma.isga.stockflow.service;

import ma.isga.stockflow.dto.UtilisateurForm;
import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.model.Utilisateur;
import ma.isga.stockflow.repository.UtilisateurRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Regles metier des comptes utilisateurs.
 *
 * US-01 : creation, modification, activation/desactivation, unicite de l'email.
 * US-02 : verrouillage temporaire apres 5 echecs.
 * US-04 : reinitialisation par l'administrateur + changement impose.
 */
@Service
@Transactional
public class UtilisateurService {

    private final UtilisateurRepository repository;
    private final PasswordEncoder encoder;
    private final PolitiqueMotDePasse politique;

    public UtilisateurService(UtilisateurRepository repository,
                              PasswordEncoder encoder,
                              PolitiqueMotDePasse politique) {
        this.repository = repository;
        this.encoder = encoder;
        this.politique = politique;
    }

    // ---------- Consultation ----------

    @Transactional(readOnly = true)
    public List<Utilisateur> lister() {
        return repository.findAllByOrderByNomAsc();
    }

    @Transactional(readOnly = true)
    public List<Utilisateur> rechercher(String terme) {
        if (terme == null || terme.isBlank()) {
            return lister();
        }
        String t = terme.trim();
        return repository
                .findByNomContainingIgnoreCaseOrEmailContainingIgnoreCaseOrderByNomAsc(t, t);
    }

    @Transactional(readOnly = true)
    public Utilisateur parId(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new MetierException("Utilisateur introuvable."));
    }

    @Transactional(readOnly = true)
    public Optional<Utilisateur> parEmail(String email) {
        return repository.findByEmailIgnoreCase(email);
    }

    @Transactional(readOnly = true)
    public long nombreTotal() {
        return repository.count();
    }

    @Transactional(readOnly = true)
    public long nombreActifs() {
        return repository.countByActifTrue();
    }

    @Transactional(readOnly = true)
    public long nombreParRole(Role role) {
        return repository.countByRole(role);
    }

    // ---------- Creation / modification (US-01) ----------

    public Utilisateur creer(UtilisateurForm form) {
        String email = normaliser(form.getEmail());

        if (repository.existsByEmailIgnoreCase(email)) {
            throw new MetierException("Cet email est deja utilise par un autre compte.");
        }
        List<String> erreurs = politique.valider(form.getMotDePasse());
        if (!erreurs.isEmpty()) {
            throw new MetierException(String.join(" ", erreurs));
        }

        Utilisateur u = new Utilisateur(
                form.getNom().trim(),
                email,
                encoder.encode(form.getMotDePasse()),
                form.getRole());
        u.setActif(form.isActif());
        // Le compte est cree avec un mot de passe provisoire : changement impose.
        u.setDoitChangerMotDePasse(true);
        return repository.save(u);
    }

    public Utilisateur modifier(Long id, UtilisateurForm form) {
        Utilisateur u = parId(id);
        String email = normaliser(form.getEmail());

        repository.findByEmailIgnoreCase(email)
                .filter(autre -> !autre.getId().equals(id))
                .ifPresent(autre -> {
                    throw new MetierException("Cet email est deja utilise par un autre compte.");
                });

        u.setNom(form.getNom().trim());
        u.setEmail(email);
        u.setRole(form.getRole());
        u.setActif(form.isActif());
        return repository.save(u);
    }

    /** Active ou desactive un compte : un compte inactif ne peut plus se connecter (US-01). */
    public Utilisateur basculerActivation(Long id) {
        Utilisateur u = parId(id);
        u.setActif(!u.isActif());
        if (u.isActif()) {
            u.deverrouiller();
        }
        return repository.save(u);
    }

    public Utilisateur deverrouiller(Long id) {
        Utilisateur u = parId(id);
        u.deverrouiller();
        return repository.save(u);
    }

    // ---------- Mots de passe (US-02, US-04) ----------

    /** Reinitialisation par un administrateur : le porteur devra changer au prochain login. */
    public Utilisateur reinitialiserMotDePasse(Long id, String motDePasseProvisoire) {
        List<String> erreurs = politique.valider(motDePasseProvisoire);
        if (!erreurs.isEmpty()) {
            throw new MetierException(String.join(" ", erreurs));
        }
        Utilisateur u = parId(id);
        u.setMotDePasse(encoder.encode(motDePasseProvisoire));
        u.setDoitChangerMotDePasse(true);
        u.deverrouiller();
        return repository.save(u);
    }

    /** Changement par l'utilisateur lui-meme. */
    public void changerMotDePasse(String email, String actuel, String nouveau, String confirmation) {
        Utilisateur u = parEmail(email)
                .orElseThrow(() -> new MetierException("Utilisateur introuvable."));

        if (!encoder.matches(actuel, u.getMotDePasse())) {
            throw new MetierException("Le mot de passe actuel est incorrect.");
        }
        if (!nouveau.equals(confirmation)) {
            throw new MetierException("Le nouveau mot de passe et sa confirmation different.");
        }
        if (encoder.matches(nouveau, u.getMotDePasse())) {
            throw new MetierException("Le nouveau mot de passe doit etre different de l'ancien.");
        }
        List<String> erreurs = politique.valider(nouveau);
        if (!erreurs.isEmpty()) {
            throw new MetierException(String.join(" ", erreurs));
        }

        u.setMotDePasse(encoder.encode(nouveau));
        u.setDoitChangerMotDePasse(false);
        u.deverrouiller();
        repository.save(u);
    }

    // ---------- Suivi des tentatives de connexion (US-02) ----------

    public void enregistrerEchec(String email) {
        repository.findByEmailIgnoreCase(normaliser(email)).ifPresent(u -> {
            u.enregistrerEchecConnexion();
            repository.save(u);
        });
    }

    public void enregistrerSucces(String email) {
        repository.findByEmailIgnoreCase(normaliser(email)).ifPresent(u -> {
            u.enregistrerSuccesConnexion();
            repository.save(u);
        });
    }

    @Transactional(readOnly = true)
    public boolean estVerrouille(String email) {
        return repository.findByEmailIgnoreCase(normaliser(email))
                .map(Utilisateur::estVerrouille)
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public Optional<LocalDateTime> finDuVerrouillage(String email) {
        return repository.findByEmailIgnoreCase(normaliser(email))
                .map(Utilisateur::getVerrouilleJusqua);
    }

    private String normaliser(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }
}
