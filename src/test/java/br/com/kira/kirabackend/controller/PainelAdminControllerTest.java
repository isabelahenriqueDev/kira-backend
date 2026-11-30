package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Tela de teste ligada: a página abre sem login (não tem dado nenhum) e sai com os cabeçalhos que
// seguram o token do admin dentro dela.
@WebMvcTest(controllers = PainelAdminController.class, properties = "kira.admin.painel-teste.ativo=true")
@Import(SecurityConfig.class)
class PainelAdminControllerTest extends BaseAcessoWeb {

    private static final String ROTA = "/painel-admin";

    private MockHttpServletResponse abrir() throws Exception {
        return mockMvc.perform(get(ROTA)).andExpect(status().isOk()).andReturn().getResponse();
    }

    private static List<String> diretivas(MockHttpServletResponse resposta) {
        return List.of(resposta.getHeader("Content-Security-Policy").split("; "));
    }

    /** Hash que o navegador calcula para o bloco embutido: SHA-256 do texto entre as tags, em Base64. */
    private static String hashDoBloco(String html, String tag) throws Exception {
        String abertura = "<" + tag + ">";
        String conteudo = html.substring(html.indexOf(abertura) + abertura.length(), html.indexOf("</" + tag + ">"));
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(conteudo.getBytes(StandardCharsets.UTF_8));
        return "'sha256-" + Base64.getEncoder().encodeToString(hash) + "'";
    }

    @Test
    @DisplayName("Sem login, a página abre como HTML em UTF-8 e sem cache")
    void abreSemLogin() throws Exception {
        mockMvc.perform(get(ROTA))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/html;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().string(containsString("data-testid=\"login-form\"")))
                // Acentos inteiros: o arquivo foi lido e devolvido em UTF-8
                .andExpect(content().string(containsString("Só contas de administrador entram")));

        // Abrir a página não confere token nem procura conta
        verifyNoInteractions(jwtTokenProvider, customUserDetailsService);
    }

    @Test
    @DisplayName("A política só deixa a página chamar a própria API e não libera nada além do combinado")
    void politicaFechada() throws Exception {
        List<String> diretivas = diretivas(abrir());

        assertTrue(diretivas.containsAll(List.of(
                "default-src 'none'",
                "connect-src 'self'",
                "img-src data:",
                "base-uri 'none'",
                "form-action 'none'",
                "frame-ancestors 'none'")), diretivas.toString());
        Set<String> nomes = diretivas.stream().map(diretiva -> diretiva.split(" ")[0]).collect(Collectors.toSet());
        assertEquals(Set.of("default-src", "connect-src", "script-src", "style-src", "img-src",
                "base-uri", "form-action", "frame-ancestors"), nomes);
    }

    @Test
    @DisplayName("Script e estilo valem só pelo hash do que vai na página: um script injetado não roda")
    void scriptEEstiloPeloHash() throws Exception {
        MockHttpServletResponse resposta = abrir();
        String html = resposta.getContentAsString(StandardCharsets.UTF_8);
        List<String> diretivas = diretivas(resposta);

        assertTrue(diretivas.contains("script-src " + hashDoBloco(html, "script")), diretivas.toString());
        assertTrue(diretivas.contains("style-src " + hashDoBloco(html, "style")), diretivas.toString());
        // 'unsafe-inline' deixaria rodar um onerror injetado; 'unsafe-eval', um eval
        assertFalse(String.join(" ", diretivas).contains("unsafe"), diretivas.toString());
        // O navegador calcula o hash sem o \r: a página tem que sair sem ele, venha como vier do Git
        assertFalse(html.contains("\r"));
    }

    @Test
    @DisplayName("Só o GET da página foi liberado: o resto continua exigindo login")
    void restoExigeLogin() throws Exception {
        mockMvc.perform(post(ROTA)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ROTA + "/index.html")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ROTA + "/qualquer")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/painel-admin.html")).andExpect(status().isUnauthorized());
    }
}
