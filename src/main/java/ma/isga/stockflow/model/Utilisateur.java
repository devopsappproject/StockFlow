package ma.isga.stockflow.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Compte utilisateur de StockFlow.
 *
 * Couvre :
 *  - US-01 : nom, email unique, role, activation/desactivation
 *  - US-02 : mot de passe hache, compteur d'echecs et verrouillage temporaire
 *  - US-04 : indicateur de changement de mot de passe obligatoire
 */
@Entity
@Table(
        name = "utilisateur",
        uniqueConstraints = @UniqueConstraint(name = "uk_utilisateur_email", columnNames = "email")
)
public class Utilisateur {

    /** Nombre d'echecs consecutifs avant verrouillage (US-02). */
    public static final int MAX_TENTATIVES = 5;

    /** Duree du verrouillage temporaire, en minutes (US-02). */
    public static final int DUREE_VERROUILLAGE_MINUTES = 15;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_utilisateur")
    private Long id;

    @Column(nullable = false, length = 100)
    private String nom;

    @Column(nullable = false, length = 150)
    private String email;

    /** Hash BCrypt, jamais le mot de passe en clair. */
    @Column(name = "mot_de_passe", nullable = false, length = 100)
    private String motDePasse;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role = Role.GESTIONNAIRE;

    @Column(nullable = false)
    private boolean actif = true;

    @Column(name = "doit_changer_mot_de_passe", nullable = false)
    private boolean doitChangerMotDePasse = false;

    @Column(name = "tentatives_echouees", nullable = false)
    private int tentativesEchouees = 0;

    @Column(name = "verrouille_jusqua")
    private LocalDateTime verrouilleJusqua;

    @Column(name = "date_creation", nullable = false)
    private LocalDateTime dateCreation = LocalDateTime.now();

    @Column(name = "derniere_connexion")
    private LocalDateTime derniereConnexion;

    protected Utilisateur() {
        // requis par JPA
    }

    public Utilisateur(String nom, String email, String motDePasse, Role role) {
        this.nom = nom;
        this.email = email;
        this.motDePasse = motDePasse;
        this.role = role;
    }

    // ---------- Regles metier ----------

    /** Le compte est-il verrouille a l'instant present ? (US-02) */
    public boolean estVerrouille() {
        return verrouilleJusqua != null && verrouilleJusqua.isAfter(LocalDateTime.now());
    }

    /** Enregistre un echec et verrouille le compte au bout de MAX_TENTATIVES. */
    public void enregistrerEchecConnexion() {
        this.tentativesEchouees++;
        if (this.tentativesEchouees >= MAX_TENTATIVES) {
            this.verrouilleJusqua = LocalDateTime.now().plusMinutes(DUREE_VERROUILLAGE_MINUTES);
        }
    }

    /** Remet les compteurs a zero apres une connexion reussie. */
    public void enregistrerSuccesConnexion() {
        this.tentativesEchouees = 0;
        this.verrouilleJusqua = null;
        this.derniereConnexion = LocalDateTime.now();
    }

    public void deverrouiller() {
        this.tentativesEchouees = 0;
        this.verrouilleJusqua = null;
    }

    public boolean estAdministrateur() {
        return role == Role.ADMINISTRATEUR;
    }

    /** Initiales affichees dans l'avatar de l'interface. */
    public String getInitiales() {
        if (nom == null || nom.isBlank()) {
            return "?";
        }
        String[] parties = nom.trim().split("\s+");
        if (parties.length == 1) {
            return parties[0].substring(0, 1).toUpperCase();
        }
        return (parties[0].charAt(0) + "" + parties[parties.length - 1].charAt(0)).toUpperCase();
    }

    // ---------- Accesseurs ----------

    public Long getId() { return id; }

    public String getNom() { return nom; }
    public void setNom(String nom) { this.nom = nom; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getMotDePasse() { return motDePasse; }
    public void setMotDePasse(String motDePasse) { this.motDePasse = motDePasse; }

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public boolean isActif() { return actif; }
    public void setActif(boolean actif) { this.actif = actif; }

    public boolean isDoitChangerMotDePasse() { return doitChangerMotDePasse; }
    public void setDoitChangerMotDePasse(boolean v) { this.doitChangerMotDePasse = v; }

    public int getTentativesEchouees() { return tentativesEchouees; }
    public void setTentativesEchouees(int t) { this.tentativesEchouees = t; }

    public LocalDateTime getVerrouilleJusqua() { return verrouilleJusqua; }
    public void setVerrouilleJusqua(LocalDateTime v) { this.verrouilleJusqua = v; }

    public LocalDateTime getDateCreation() { return dateCreation; }

    public LocalDateTime getDerniereConnexion() { return derniereConnexion; }
}
