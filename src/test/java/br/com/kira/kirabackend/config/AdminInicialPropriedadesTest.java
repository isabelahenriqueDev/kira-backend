package br.com.kira.kirabackend.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminInicialPropriedadesTest {

    private static final String SENHA = "S3nha-do-Admin!";

    /** Só a leitura das propriedades, como o Spring faz na subida, sem o resto da aplicação. */
    private final ApplicationContextRunner subida = new ApplicationContextRunner().withUserConfiguration(Leitura.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AdminInicialPropriedades.class)
    static class Leitura {
    }

    @Test
    @DisplayName("Lê kira.admin.email, nome e senha, e a propriedade da tela de teste no mesmo prefixo não atrapalha")
    void leAsTresPropriedades() {
        subida.withPropertyValues(
                        "kira.admin.email=isabela.admin@kira.test",
                        "kira.admin.nome=Isabela Admin",
                        "kira.admin.senha=" + SENHA,
                        "kira.admin.painel-teste.ativo=true")
                .run(contexto -> {
                    AdminInicialPropriedades lidas = contexto.getBean(AdminInicialPropriedades.class);
                    assertEquals("isabela.admin@kira.test", lidas.email());
                    assertEquals("Isabela Admin", lidas.nome());
                    assertEquals(SENHA, lidas.senha());
                });
    }

    @Test
    @DisplayName("Sem as propriedades, as três ficam sem valor e a subida não falha")
    void semAsPropriedades() {
        subida.run(contexto ->
                assertTrue(contexto.getBean(AdminInicialPropriedades.class).semNenhumValor()));
    }

    @Test
    @DisplayName("Senha com \"#{\" e \"${\" chega como foi escrita: não é tratada como expressão nem como outra variável")
    void senhaComCaracteresDeExpressao() {
        String senha = "Kira#{2026}${admin}!";

        // Como no application.yml: a propriedade aponta para a variável do .env, e é a variável que traz a senha
        subida.withPropertyValues("kira.admin.senha=${KIRA_ADMIN_SENHA:}", "KIRA_ADMIN_SENHA=" + senha)
                .run(contexto -> assertEquals(senha, contexto.getBean(AdminInicialPropriedades.class).senha()));
    }

    @Test
    @DisplayName("Impresso, o objeto não mostra a senha nem o e-mail inteiro")
    void impressoNaoMostraSenhaNemEmail() {
        AdminInicialPropriedades propriedades =
                new AdminInicialPropriedades("isabela.admin@kira.test", "Isabela Admin", SENHA);

        assertEquals("AdminInicialPropriedades[email=is***@kira.test]", propriedades.toString());
    }

    @Test
    @DisplayName("Normalizar tira os espaços e as maiúsculas do e-mail, os espaços do nome e deixa a senha como veio")
    void normalizaEmailENome() {
        AdminInicialPropriedades normalizadas =
                new AdminInicialPropriedades("  Isabela.Admin@Kira.Test ", "  Isabela Admin ", " senha com espaço ")
                        .normalizadas();

        assertEquals("isabela.admin@kira.test", normalizadas.email());
        assertEquals("Isabela Admin", normalizadas.nome());
        assertEquals(" senha com espaço ", normalizadas.senha());
    }

    @Test
    @DisplayName("Normalizar sem valores não falha: o que não veio continua sem valor")
    void normalizaSemValores() {
        AdminInicialPropriedades normalizadas = new AdminInicialPropriedades(null, null, null).normalizadas();

        assertNull(normalizadas.email());
        assertNull(normalizadas.nome());
        assertNull(normalizadas.senha());
    }
}
