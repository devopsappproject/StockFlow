package ma.isga.stockflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import ma.isga.stockflow.repository.FournisseurRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FournisseurWebTest {
    @Autowired MockMvc mvc;
    @Autowired FournisseurRepository repository;

    @Test
    @WithMockUser(roles = "GESTIONNAIRE")
    void creation() throws Exception {
        mvc.perform(get("/fournisseurs/nouveau")).andExpect(status().isOk());
        mvc.perform(
                        post("/fournisseurs")
                                .with(csrf())
                                .param("nom", " ACME ")
                                .param("email", "contact@acme.ma")
                                .param("telephone", "+212 600000000"))
                .andExpect(redirectedUrl("/fournisseurs/nouveau"))
                .andExpect(flash().attributeExists("messageSucces"));
        assertThat(repository.findAll())
                .singleElement()
                .satisfies(f -> assertThat(f.getNom()).isEqualTo("ACME"));
    }

    @Test
    @WithMockUser(roles = "GESTIONNAIRE")
    void validation() throws Exception {
        mvc.perform(
                        post("/fournisseurs")
                                .with(csrf())
                                .param("nom", " ")
                                .param("email", "invalid")
                                .param("telephone", "abc"))
                .andExpect(status().isOk())
                .andExpect(
                        model().attributeHasFieldErrors(
                                        "fournisseur", "nom", "email", "telephone"));
        assertThat(repository.count()).isZero();
    }

    @Test
    @WithMockUser(roles = "GESTIONNAIRE")
    void csrfRequired() throws Exception {
        mvc.perform(post("/fournisseurs").param("nom", "ACME").param("email", "a@acme.ma"))
                .andExpect(redirectedUrl("/login?expiree"));
        assertThat(repository.count()).isZero();
    }

    @Test
    void loginRequired() throws Exception {
        mvc.perform(get("/fournisseurs/nouveau")).andExpect(status().is3xxRedirection());
    }
}
