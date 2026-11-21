package ma.isga.stockflow;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

@SpringBootTest
@AutoConfigureMockMvc
class HistoriqueWebTest {
    @Autowired MockMvc mvc;
    @Test @WithMockUser(roles="GESTIONNAIRE")
    void consultationEtDatesInvalides() throws Exception {
        mvc.perform(get("/stock/historique").param("type","ENTREE").param("utilisateur","admin"))
                .andExpect(status().isOk()).andExpect(model().attributeExists("resultat"));
        mvc.perform(get("/stock/historique").param("debut","2026-11-21").param("fin","2026-11-20"))
                .andExpect(status().isOk()).andExpect(model().attributeExists("messageErreur"));
        mvc.perform(post("/stock/historique").with(csrf())).andExpect(status().isMethodNotAllowed());
    }
    @Test
    void connexionObligatoire() throws Exception {
        mvc.perform(get("/stock/historique")).andExpect(status().is3xxRedirection());
    }
}
