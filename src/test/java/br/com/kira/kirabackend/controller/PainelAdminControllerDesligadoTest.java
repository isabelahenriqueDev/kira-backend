package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySourcesPropertyResolver;
import org.springframework.core.io.ClassPathResource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

// Tela de teste desligada: o controller nem é registrado e o endereço responde como qualquer um que não existe.
// A propriedade vai escrita aqui porque o .env da máquina pode ligá-la (é para isso que ela serve no local).
@WebMvcTest(controllers = PainelAdminController.class, properties = "kira.admin.painel-teste.ativo=false")
@Import(SecurityConfig.class)
class PainelAdminControllerDesligadoTest extends BaseAcessoWeb {

    @Autowired
    private ApplicationContext contexto;

    @Test
    @DisplayName("Desligada, a rota responde 404 e o controller não existe")
    void desligada404() throws Exception {
        mockMvc.perform(get("/painel-admin"))
                .andExpect(erro(404, "NAO_ENCONTRADO", "/painel-admin"));

        assertTrue(contexto.getBeansOfType(PainelAdminController.class).isEmpty());
    }

    @Test
    @DisplayName("O padrão do application.yml é desligada: sem a variável, a tela não existe")
    void padraoDesligada() throws Exception {
        // Só o application.yml, sem o ambiente nem o .env: o que vale é o padrão escrito no arquivo
        MutablePropertySources fontes = new MutablePropertySources();
        new YamlPropertySourceLoader().load("application.yml", new ClassPathResource("application.yml"))
                .forEach(fontes::addLast);

        assertEquals("false", new PropertySourcesPropertyResolver(fontes).getProperty("kira.admin.painel-teste.ativo"));
    }
}
