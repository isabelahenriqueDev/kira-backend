package br.com.kira.kirabackend.dto.request;

import br.com.kira.kirabackend.domain.enums.Genero;
import br.com.kira.kirabackend.domain.enums.TipoEstabelecimento;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Cadastro: CPF, CNPJ e idade mínima conferidos no backend (RN09)")
class DocumentoEIdadeDoCadastroTest {

    private static final String CPF_VALIDO = "52998224725";
    private static final String CNPJ_VALIDO = "11222333000181";
    private static final LocalDate ADULTA = LocalDate.of(1995, 1, 1);

    private static ValidatorFactory fabrica;
    private static Validator validator;

    @BeforeAll
    static void criarValidator() {
        fabrica = Validation.buildDefaultValidatorFactory();
        validator = fabrica.getValidator();
    }

    @AfterAll
    static void fecharValidator() {
        fabrica.close();
    }

    private static ClienteRegistroRequest cliente(String cpf, LocalDate nascimento) {
        return new ClienteRegistroRequest("Ana Souza", "ana@example.com", "Senha1234", "62999990000",
                cpf, nascimento, Genero.FEMININO, null, null, null);
    }

    private static EmpresaRegistroRequest estudio(String cnpj, String cpf, LocalDate nascimento) {
        return new EmpresaRegistroRequest("Estúdio Kira", "estudio@example.com", "Senha1234", "62999990001",
                cnpj, cpf, null, nascimento, null, null, null, List.of("Cabelo"), null,
                TipoEstabelecimento.ESTABELECIMENTO);
    }

    private static Set<String> violacoes(Object request) {
        return validator.validate(request).stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .collect(Collectors.toSet());
    }

    @Nested
    @DisplayName("Conferência do CPF")
    class Cpf {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"52998224725", "529.982.247-25", "11144477735", "12345678909"})
        @DisplayName("CPF com dígitos verificadores certos é aceito, com ou sem pontuação")
        void valido(String cpf) {
            assertTrue(CpfValido.Validador.valido(cpf));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"12345678901", "52998224726", "11111111111", "5299822472", "529982247250", "abcdefghijk"})
        @DisplayName("CPF com dígito errado, repetido ou tamanho errado é recusado")
        void invalido(String cpf) {
            assertFalse(CpfValido.Validador.valido(cpf));
        }
    }

    @Nested
    @DisplayName("Conferência do CNPJ")
    class Cnpj {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"11222333000181", "11.222.333/0001-81", "11444777000161", "45723174000110"})
        @DisplayName("CNPJ com dígitos verificadores certos é aceito, com ou sem pontuação")
        void valido(String cnpj) {
            assertTrue(CnpjValido.Validador.valido(cnpj));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"11222333000182", "12345678000199", "00000000000000", "1122233300018", "112223330001810"})
        @DisplayName("CNPJ com dígito errado, repetido ou tamanho errado é recusado")
        void invalido(String cnpj) {
            assertFalse(CnpjValido.Validador.valido(cnpj));
        }
    }

    @Nested
    @DisplayName("Idade mínima de 18 anos")
    class Idade {

        private final LocalDate hoje = LocalDate.of(2026, 11, 29);

        @Test
        @DisplayName("Faz 18 anos hoje: aceita")
        void fazDezoitoHoje() {
            assertTrue(MaiorDeIdade.Validador.maiorDeIdade(LocalDate.of(2008, 11, 29), hoje));
        }

        @Test
        @DisplayName("Faz 18 anos amanhã: recusa")
        void fazDezoitoAmanha() {
            assertFalse(MaiorDeIdade.Validador.maiorDeIdade(LocalDate.of(2008, 11, 30), hoje));
        }

        @Test
        @DisplayName("Nascida em 29/02: completa 18 anos em 28/02 nos anos sem 29/02")
        void nascidaEm29DeFevereiro() {
            LocalDate nascimento = LocalDate.of(2008, 2, 29);
            assertFalse(MaiorDeIdade.Validador.maiorDeIdade(nascimento, LocalDate.of(2026, 2, 27)));
            assertTrue(MaiorDeIdade.Validador.maiorDeIdade(nascimento, LocalDate.of(2026, 2, 28)));
        }
    }

    @Nested
    @DisplayName("Cadastro da cliente")
    class CadastroCliente {

        @Test
        @DisplayName("CPF válido e maior de idade: sem erro")
        void valido() {
            assertTrue(violacoes(cliente(CPF_VALIDO, ADULTA)).isEmpty());
        }

        @Test
        @DisplayName("CPF inválido: erro no campo cpf")
        void cpfInvalido() {
            assertEquals(Set.of("cpf: CPF inválido"), violacoes(cliente("12345678901", ADULTA)));
        }

        @Test
        @DisplayName("Menor de 18 anos: erro no campo dataNascimento")
        void menorDeIdade() {
            assertEquals(Set.of("dataNascimento: É preciso ter pelo menos 18 anos"),
                    violacoes(cliente(CPF_VALIDO, LocalDate.now().minusYears(17))));
        }

        @Test
        @DisplayName("CPF em branco continua com a mensagem de obrigatório, sem repetir CPF inválido")
        void cpfEmBranco() {
            assertEquals(Set.of("cpf: CPF é obrigatório"), violacoes(cliente("", ADULTA)));
        }
    }

    @Nested
    @DisplayName("Cadastro do estúdio")
    class CadastroEstudio {

        @Test
        @DisplayName("Com CNPJ válido ou com CPF válido: sem erro")
        void valido() {
            assertTrue(violacoes(estudio(CNPJ_VALIDO, null, ADULTA)).isEmpty());
            assertTrue(violacoes(estudio(null, CPF_VALIDO, ADULTA)).isEmpty());
        }

        @Test
        @DisplayName("CNPJ inválido: erro no campo cnpj")
        void cnpjInvalido() {
            assertEquals(Set.of("cnpj: CNPJ inválido"), violacoes(estudio("12345678000199", null, ADULTA)));
        }

        @Test
        @DisplayName("CPF inválido: erro no campo cpf")
        void cpfInvalido() {
            assertEquals(Set.of("cpf: CPF inválido"), violacoes(estudio(null, "12345678901", ADULTA)));
        }

        @Test
        @DisplayName("Sem CPF e sem CNPJ: pede um dos dois")
        void semDocumento() {
            assertEquals(Set.of("documentoInformado: Informe o CPF ou o CNPJ"), violacoes(estudio(null, "  ", ADULTA)));
        }

        @Test
        @DisplayName("Sem data de nascimento: obrigatória também para o estúdio")
        void semNascimento() {
            assertEquals(Set.of("dataNascimento: Data de nascimento é obrigatória"),
                    violacoes(estudio(CNPJ_VALIDO, null, null)));
        }

        @Test
        @DisplayName("Responsável menor de 18 anos: recusa")
        void menorDeIdade() {
            assertEquals(Set.of("dataNascimento: É preciso ter pelo menos 18 anos"),
                    violacoes(estudio(CNPJ_VALIDO, null, LocalDate.now().minusYears(17))));
        }
    }

    @Nested
    @DisplayName("Edição de perfil")
    class EdicaoDePerfil {

        @Test
        @DisplayName("Cliente não pode trocar a data de nascimento para menor de 18 anos")
        void clienteMenorDeIdade() {
            var perfil = new ClientePerfilRequest("Ana Souza", "62999990000", LocalDate.now().minusYears(17),
                    Genero.FEMININO, null, null, null);
            assertEquals(Set.of("dataNascimento: É preciso ter pelo menos 18 anos"), violacoes(perfil));
        }
    }
}
