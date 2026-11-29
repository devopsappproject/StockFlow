package ma.isga.stockflow;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import ma.isga.stockflow.repository.FournisseurRepository;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.assertThat;
@Tag("integration")
@SpringBootTest @AutoConfigureMockMvc @Transactional
class FournisseurWebTest {
 @Autowired MockMvc mvc;
 @Autowired FournisseurRepository repository;
 @Test @WithMockUser(roles="GESTIONNAIRE")
 void repertoireFiltreEtOuvreLaFiche() throws Exception {
  var atlas = new ma.isga.stockflow.model.Fournisseur();
  atlas.setNom("Atlas");
  atlas.setEmail("atlas@example.com");
  repository.save(atlas);
  var autre = new ma.isga.stockflow.model.Fournisseur();
  autre.setNom("Rif");
  autre.setEmail("rif@example.com");
  repository.save(autre);
  mvc.perform(get("/fournisseurs").param("q", "AT"))
   .andExpect(status().isOk())
   .andExpect(model().attribute("fournisseurs", org.hamcrest.Matchers.contains(atlas)))
   .andExpect(content().string(org.hamcrest.Matchers.containsString("/fournisseurs/nouveau")));
  mvc.perform(get("/fournisseurs/" + atlas.getId())).andExpect(status().isOk())
   .andExpect(view().name("fournisseurs/detail"))
   .andExpect(model().attribute("fournisseur", atlas))
   .andExpect(model().attributeExists("produits", "commandes"))
   .andExpect(content().string(org.hamcrest.Matchers.containsString("Atlas")))
   .andExpect(content().string(org.hamcrest.Matchers.containsString("atlas@example.com")));
 }

 @Test @WithMockUser(roles="GESTIONNAIRE") void creation() throws Exception {
  mvc.perform(get("/fournisseurs/nouveau")).andExpect(status().isOk());
  mvc.perform(post("/fournisseurs").with(csrf()).param("nom"," ACME ").param("email","contact@acme.ma").param("telephone","+212 600000000"))
   .andExpect(redirectedUrl("/fournisseurs")).andExpect(flash().attributeExists("messageSucces"));
  assertThat(repository.findAll()).singleElement().satisfies(f -> assertThat(f.getNom()).isEqualTo("ACME"));
 }
 @Test @WithMockUser(roles="GESTIONNAIRE") void validation() throws Exception {
  mvc.perform(post("/fournisseurs").with(csrf()).param("nom"," ").param("email","invalid").param("telephone","abc"))
   .andExpect(status().isOk()).andExpect(model().attributeHasFieldErrors("fournisseur","nom","email","telephone"));
  assertThat(repository.count()).isZero();
 }
 @Test @WithMockUser(roles="GESTIONNAIRE") void nomDupliqueRefuse() throws Exception {
  var atlas = new ma.isga.stockflow.model.Fournisseur();
  atlas.setNom("Atlas");
  atlas.setEmail("atlas@example.com");
  repository.save(atlas);
  mvc.perform(post("/fournisseurs").with(csrf()).param("nom"," atlas ").param("email","autre@atlas.ma"))
   .andExpect(status().isOk())
   .andExpect(view().name("fournisseurs/formulaire"))
   .andExpect(model().attribute("messageErreur", org.hamcrest.Matchers.containsString("existe deja")));
  assertThat(repository.count()).isEqualTo(1);
 }
 @Test @WithMockUser(roles="GESTIONNAIRE") void csrfRequired() throws Exception {
  mvc.perform(post("/fournisseurs").param("nom","ACME").param("email","a@acme.ma")).andExpect(redirectedUrl("/login?expiree"));
  assertThat(repository.count()).isZero();
 }
 @Test void loginRequired() throws Exception {mvc.perform(get("/fournisseurs/nouveau")).andExpect(status().is3xxRedirection());}
}
