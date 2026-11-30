package br.com.kira.kirabackend.controller;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Lê o HTML da tela de teste do admin e trava o que não pode voltar: a página guarda o token de um admin
// e mostra nome, e-mail, comentário e mensagem escritos por quem usa o app.
class PainelAdminPaginaTest {

    // O que aponta para algum endereço: src e href (em tag ou no script), url() e @import do estilo
    private static final Pattern ENDERECO = Pattern.compile(
            "\\b(?:src|href)\\s*=\\s*[\"']?([^\"'\\s>]*)"
                    + "|url\\(\\s*[\"']?([^\"')\\s]*)"
                    + "|@import\\s+[\"']?([^\"';\\s]*)",
            Pattern.CASE_INSENSITIVE);

    private static String html;

    @BeforeAll
    static void lerPagina() throws IOException {
        html = new ClassPathResource("painel-admin/index.html").getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("Nada vem de fora: nenhum src, href, url() ou @import aponta para outro endereço")
    void nadaVemDeFora() {
        List<String> enderecos = new ArrayList<>();
        Matcher achado = ENDERECO.matcher(html);
        while (achado.find()) {
            for (int grupo = 1; grupo <= achado.groupCount(); grupo++) {
                if (achado.group(grupo) != null) {
                    enderecos.add(achado.group(grupo));
                }
            }
        }

        // O único endereço da página é o ícone vazio da aba, que não gera pedido nenhum
        assertEquals(List.of("data:,"), enderecos);
        assertFalse(html.contains("http://") || html.contains("https://"), "endereço absoluto na página");
    }

    @ParameterizedTest(name = "sem {0}")
    @ValueSource(strings = {
            "innerHTML", "outerHTML", "insertAdjacentHTML", "document.write",
            // Outros caminhos que também interpretam texto como HTML ou como código
            "createContextualFragment", "setHTMLUnsafe", "srcdoc", "eval("})
    @DisplayName("Dado da API nunca entra na página como HTML")
    void nadaEntraComoHtml(String proibido) {
        assertFalse(html.contains(proibido), "a página não pode usar " + proibido);
    }

    @Test
    @DisplayName("O token fica só no sessionStorage: fechar a aba encerra a sessão")
    void tokenSoNaAba() {
        assertTrue(html.contains("sessionStorage"));
        assertFalse(html.contains("localStorage"));
    }

    // Quem automatiza a tela acha os elementos por estes nomes: mudar um deles quebra esse uso
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "login-form", "login-email", "login-senha", "login-entrar", "login-erro", "sessao-nome", "sair", "aviso",
            "aba-indicadores", "aba-usuarios", "aba-agendamentos", "aba-avaliacoes", "aba-verificacoes",
            "ind-data-inicio", "ind-data-fim", "ind-aplicar", "ind-limpar", "ind-clientes", "ind-estudios",
            "ind-total-agendamentos", "ind-avaliacoes", "ind-verificacoes", "ind-erro",
            "usr-busca", "usr-tipo", "usr-ativo", "usr-verificacao", "usr-buscar", "usr-linha", "usr-vazio",
            "usr-total", "usr-pagina", "usr-anterior", "usr-proxima", "usr-erro",
            "det-painel", "det-nome", "det-email", "det-telefone", "det-tipo", "det-situacao", "det-documento",
            "det-cidade", "det-verificacao", "det-criada-em", "det-total-agendamentos", "det-avaliacoes-feitas",
            "det-avaliacoes-recebidas", "det-bloquear", "det-desbloquear", "det-nova-senha", "det-confirmar-senha",
            "det-salvar-senha", "det-erro", "det-fechar", "det-ver-agendamentos", "det-ver-avaliacoes",
            "confirmar-dialogo", "confirmar-texto", "confirmar-sim", "confirmar-nao",
            "ver-linha", "ver-aprovar", "ver-reprovar", "ver-vazio", "ver-erro",
            "age-status", "age-data-inicio", "age-data-fim", "age-conta", "age-limpar-conta", "age-buscar",
            "age-linha", "age-ver-conversa", "age-vazio", "age-total", "age-pagina", "age-anterior", "age-proxima",
            "age-erro",
            "ava-tipo", "ava-nota", "ava-data-inicio", "ava-data-fim", "ava-conta", "ava-limpar-conta", "ava-buscar",
            "ava-linha", "ava-vazio", "ava-total", "ava-pagina", "ava-anterior", "ava-proxima", "ava-erro",
            "est-painel", "est-nota", "est-total-avaliacoes", "est-fotos", "est-descricao", "est-servico",
            "est-funcionaria", "est-horario", "est-vazio-servicos", "est-vazio-funcionarias", "est-erro",
            "conv-painel", "conv-mensagem", "conv-vazio", "conv-erro", "conv-fechar"})
    @DisplayName("Os data-testid combinados para automatizar a tela existem")
    void dataTestidCombinado(String nome) {
        // Na marcação (data-testid="nome") ou no script que cria a linha ('nome')
        assertTrue(html.contains("data-testid=\"" + nome + "\"") || html.contains("'" + nome + "'"),
                "falta o data-testid " + nome);
    }

    @Test
    @DisplayName("Cada status de agendamento ganha o próprio data-testid (ind-status-CONCLUIDO)")
    void dataTestidPorStatus() {
        assertTrue(html.contains("'ind-status-' + status"));
    }
}
